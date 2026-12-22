package ua.nure.leaktrack.service;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Rejects URL features that can redirect a connection away from the explicitly named database. */
public record DatabaseTarget(String host,int port,String database) {
    /** Requires a direct Neon endpoint and explicit, fail-closed transport settings. */
    public static DatabaseTarget remote(String jdbc, Set<String> allowed) {
        DatabaseTarget target = parse(jdbc, allowed);
        try {
            URI uri = URI.create(jdbc.substring(5));
            var parameters = new java.util.HashMap<String, String>();
            Set<String> supported = Set.of("currentschema", "sslmode", "sslfactory", "connecttimeout",
                    "sockettimeout", "tcpkeepalive", "channelbinding", "applicationname");
            if (uri.getRawQuery() == null) throw new IllegalArgumentException();
            for (String item : uri.getRawQuery().split("&", -1)) {
                String[] pair = item.split("=", 2);
                String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT);
                if (pair.length != 2 || !supported.contains(key)
                        || parameters.putIfAbsent(key, URLDecoder.decode(pair[1], StandardCharsets.UTF_8)) != null)
                    throw new IllegalArgumentException();
            }
            if (!target.host().endsWith(".neon.tech") || target.host().contains("-pooler.") || target.port() != 5432
                    || !"public".equals(parameters.get("currentschema"))
                    || !"verify-full".equals(parameters.get("sslmode"))
                    || !"org.postgresql.ssl.DefaultJavaSSLFactory".equals(parameters.get("sslfactory"))
                    || !"true".equals(parameters.get("tcpkeepalive"))
                    || !"require".equals(parameters.get("channelbinding"))) throw new IllegalArgumentException();
            int connect = Integer.parseInt(parameters.getOrDefault("connecttimeout", "0"));
            int socket = Integer.parseInt(parameters.getOrDefault("sockettimeout", "0"));
            if (connect < 1 || connect > 30 || socket < 1 || socket > 300) throw new IllegalArgumentException();
            return target;
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("A direct Neon URL with verified TLS and required channel binding is required");
        }
    }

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
