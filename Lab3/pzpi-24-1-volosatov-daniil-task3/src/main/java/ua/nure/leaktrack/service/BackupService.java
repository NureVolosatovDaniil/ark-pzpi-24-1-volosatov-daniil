package ua.nure.leaktrack.service;

import java.io.IOException;
import java.nio.file.*;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import ua.nure.leaktrack.exception.ApiException;
import static ua.nure.leaktrack.persistence.entity.UserRole.ADMINISTRATOR;

@Service
public class BackupService {
    public record Archive(UUID id,long bytes) { }
    private final Environment env;private final AccessService access;
    public BackupService(Environment env,AccessService access) {this.env=env;this.access=access;}
    public synchronized Archive create() {
        access.require(ADMINISTRATOR); enabled();
        String url=env.getRequiredProperty("spring.datasource.url");
        var target=remote() ? DatabaseTarget.remote(url,Set.of("leaktrack_db"))
                : DatabaseTarget.parse(url,Set.of("leaktrack_lab3_db","leaktrack_lab3_test_db","leaktrack_lab3_recovery_db"));
        String username=remote() ? archiveCredential("username") : env.getRequiredProperty("spring.datasource.username");
        String password=remote() ? archiveCredential("password") : env.getRequiredProperty("spring.datasource.password");
        UUID id=UUID.randomUUID();Path archive=path(id);
        Path staging=archive.resolveSibling(id+".partial");
        try {
            Files.createDirectories(archive.getParent());
            protect(archive.getParent(),true);
            Files.createFile(staging);protect(staging,false);
            run(List.of(binary("pg_dump"),"--format=custom","--no-owner","--no-acl","--file",staging.toString()),
                    target,username,password);
            Files.move(staging,archive,StandardCopyOption.ATOMIC_MOVE);
            return new Archive(id,Files.size(archive));
        } catch(IOException failure) {throw unavailable();}
        finally {try {Files.deleteIfExists(staging);} catch(IOException ignored) { }}
    }
    public List<Archive> list() {
        access.require(ADMINISTRATOR);enabled();
        Path directory=path(UUID.randomUUID()).getParent();
        if(!Files.isDirectory(directory)) return List.of();
        try(var files=Files.list(directory)) {
            List<Archive> result=new ArrayList<>();
            for(Path file:files.filter(value->value.getFileName().toString().endsWith(".dump")).toList()) {
                String name=file.getFileName().toString();UUID id;
                try {id=UUID.fromString(name.substring(0,name.length()-5));} catch(IllegalArgumentException ignored) {continue;}
                if(!Files.isSymbolicLink(file)) result.add(new Archive(id,Files.size(file)));
            }
            return List.copyOf(result);
        } catch(IOException failure) {throw unavailable();}
    }
    public synchronized void recover(UUID id) {
        access.require(ADMINISTRATOR);enabled();
        if(!env.getProperty("leaktrack.recovery.enabled",Boolean.class,false)) throw ApiException.forbidden();
        Path archive=path(id);
        if(!Files.isRegularFile(archive,LinkOption.NOFOLLOW_LINKS)) throw ApiException.notFound();
        String url=env.getRequiredProperty("leaktrack.recovery.url");
        var target=remote() ? DatabaseTarget.remote(url,Set.of("leaktrack_lab3_recovery_db"))
                : DatabaseTarget.parse(url,Set.of("leaktrack_lab3_recovery_db"));
        String username=env.getRequiredProperty("leaktrack.recovery.username");
        String password=env.getRequiredProperty("leaktrack.recovery.password");
        Properties credentials=new Properties();credentials.setProperty("user",username);credentials.setProperty("password",password);
        try(var connection=DriverManager.getConnection(url,credentials);
                var statement=connection.createStatement()) {
            statement.setQueryTimeout(5);
            try(var rs=statement.executeQuery("SELECT current_database(), (SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_toast%')")) {
                rs.next();
                if(!target.database().equals(rs.getString(1)) || rs.getLong(2)!=0) throw ApiException.conflict("RECOVERY_TARGET_NOT_EMPTY");
            }
            Path contents=Files.createTempFile(archive.getParent(),"restore-",".toc");
            protect(contents,false);
            try {
                run(List.of(binary("pg_restore"),"--list",archive.toString()),target,username,password,contents);
                Files.write(contents,restoreContents(Files.readAllLines(contents)));
                // An empty PostgreSQL database already has public; omit only its CREATE SCHEMA entry.
                run(List.of(binary("pg_restore"),"--no-owner","--no-acl","--exit-on-error","--single-transaction",
                        "--use-list",contents.toString(),"--dbname",target.database(),archive.toString()),target,username,password);
            } finally {Files.deleteIfExists(contents);}
        } catch(java.sql.SQLException | IOException failure) {throw unavailable();}
    }
    private void protect(Path path,boolean directory) throws IOException {
        var acl=Files.getFileAttributeView(path,java.nio.file.attribute.AclFileAttributeView.class);
        if(acl!=null) {
            var entry=java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.ALLOW)
                    .setPrincipal(Files.getOwner(path)).setPermissions(java.nio.file.attribute.AclEntryPermission.values());
            if(directory) entry.setFlags(java.nio.file.attribute.AclEntryFlag.FILE_INHERIT,java.nio.file.attribute.AclEntryFlag.DIRECTORY_INHERIT);
            acl.setAcl(List.of(entry.build()));
        } else {
            Files.setPosixFilePermissions(path,java.nio.file.attribute.PosixFilePermissions.fromString(directory?"rwx------":"rw-------"));
        }
    }
    private Path path(UUID id) {
        Path directory=Path.of(env.getProperty("leaktrack.backup.directory","var/backups")).toAbsolutePath().normalize();
        Path archive=directory.resolve(id+".dump");
        if(Files.isSymbolicLink(directory) || Files.isSymbolicLink(archive)) throw ApiException.forbidden();
        return archive;
    }
    private String binary(String name) {
        String directory=env.getProperty("leaktrack.postgres-bin","");
        return directory.isBlank()?name:Path.of(directory,name+(System.getProperty("os.name").startsWith("Windows")?".exe":"")).toString();
    }
    private void enabled() {if(!env.getProperty("leaktrack.backup.enabled",Boolean.class,false)) throw ApiException.forbidden();}
    static List<String> restoreContents(List<String> lines) {
        return lines.stream().filter(line -> !line.matches("^\\d+;\\s+\\d+\\s+\\d+\\s+SCHEMA\\s+-\\s+public\\s+.*$")).toList();
    }
    private boolean remote() {return env.acceptsProfiles(Profiles.of("render"));}
    private String archiveCredential(String name) {
        String value=env.getProperty("leaktrack.backup."+name,"");
        if(value.isBlank()) throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"ARCHIVE_CREDENTIALS_REQUIRED");
        return value;
    }
    static Map<String,String> toolEnvironment(Map<String,String> inherited,DatabaseTarget target,
            String user,String password,String mode,String root,String binding,boolean remote) {
        if(!Set.of("disable","allow","prefer","require","verify-ca","verify-full").contains(mode)
                || !Set.of("disable","prefer","require").contains(binding)
                || (remote && (!"verify-full".equals(mode) || !"require".equals(binding) || root.isBlank())))
            throw new IllegalArgumentException("Invalid PostgreSQL archive TLS configuration");
        if(!root.isBlank() && !Files.isRegularFile(Path.of(root)))
            throw new IllegalArgumentException("PostgreSQL archive CA file is unavailable");
        Map<String,String> variables=new HashMap<>(inherited);
        variables.keySet().removeIf(key->key.toUpperCase(Locale.ROOT).startsWith("PG"));
        variables.put("PGHOST",target.host());variables.put("PGPORT",Integer.toString(target.port()));
        variables.put("PGDATABASE",target.database());variables.put("PGUSER",user);variables.put("PGPASSWORD",password);
        variables.put("PGCONNECT_TIMEOUT",remote?"10":"5");variables.put("PGSSLMODE",mode);
        variables.put("PGCHANNELBINDING",binding);
        if(!root.isBlank()) variables.put("PGSSLROOTCERT",Path.of(root).toAbsolutePath().toString());
        return variables;
    }
    private void run(List<String> command,DatabaseTarget target,String user,String password) {
        run(command,target,user,password,null);
    }
    private void run(List<String> command,DatabaseTarget target,String user,String password,Path output) {
        Process process=null;
        try {
            ProcessBuilder builder=new ProcessBuilder(command);
            var variables=builder.environment();
            var configured=toolEnvironment(variables,target,user,password,env.getProperty("leaktrack.backup.ssl-mode","prefer"),
                    env.getProperty("leaktrack.backup.ssl-root-cert",""),env.getProperty("leaktrack.backup.channel-binding","prefer"),remote());
            variables.clear();variables.putAll(configured);
            Duration timeout=env.getProperty("leaktrack.backup.process-timeout",Duration.class,Duration.ofSeconds(60));
            if(timeout.compareTo(Duration.ofSeconds(1))<0 || timeout.compareTo(Duration.ofMinutes(10))>0)
                throw new IllegalArgumentException("Archive timeout must be between one second and ten minutes");
            if(output==null) builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);else builder.redirectOutput(output.toFile());
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            process=builder.start();process.getOutputStream().close();
            if(!process.waitFor(timeout.toMillis(),TimeUnit.MILLISECONDS)) {process.destroyForcibly();throw unavailable();}
            if(process.exitValue()!=0) throw unavailable();
        } catch(IOException failure) {throw unavailable();}
        catch(InterruptedException interrupted) {Thread.currentThread().interrupt();throw unavailable();}
        finally {if(process!=null && process.isAlive()) process.destroyForcibly();}
    }
    private ApiException unavailable() {
        return new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"DATABASE_ARCHIVE_UNAVAILABLE");
    }
}
