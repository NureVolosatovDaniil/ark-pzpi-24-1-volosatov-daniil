package ua.nure.leaktrack.service;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Rejects URL features that can redirect a connection away from the explicitly named database. */
public record DatabaseTarget(String host,int port,String database) {
    public static DatabaseTarget parse(String jdbc,Set<String> allowed) {
        try {
            if(jdbc==null || !jdbc.startsWith("jdbc:postgresql://")) throw new IllegalArgumentException();
            URI uri=URI.create(jdbc.substring(5));
            String database=uri.getPath()==null?"":uri.getPath().substring(1);
            if(uri.getHost()==null || uri.getUserInfo()!=null || uri.getFragment()!=null || !allowed.contains(database))
                throw new IllegalArgumentException();
            if(uri.getRawQuery()!=null) for(String item:uri.getRawQuery().split("&")) {
                String key=URLDecoder.decode(item.split("=",2)[0],StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT);
                if(Set.of("user","password","service","dbname","host","port","options").contains(key)) throw new IllegalArgumentException();
            }
            return new DatabaseTarget(uri.getHost(),uri.getPort()<0?5432:uri.getPort(),database);
        } catch(IllegalArgumentException invalid) {
            throw new IllegalArgumentException("An explicit dedicated PostgreSQL database URL is required");
        }
    }
}
