package com.homeread.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "homeread")
public class HomeReadProperties {

    private Jwt jwt = new Jwt();
    private Storage storage = new Storage();
    private Convert convert = new Convert();
    private InitAdmin initAdmin = new InitAdmin();

    @Data
    public static class Jwt {
        private String secret;
        private long accessTokenExpireSeconds = 7200;
        private long refreshTokenExpireSeconds = 2592000;
    }

    @Data
    public static class Storage {
        private String rootDir = "../storage";
        private boolean useNginxAccel = false;
        private String nginxAccelPrefix = "/_internal_files";
        private int diskWarnThresholdPercent = 80;
        private int tmpRetentionHours = 24;
        private int maxCoverWidth = 400;
        private int maxEpubImageWidth = 1600;
    }

    @Data
    public static class Convert {
        private String pythonBin = "python3";
        private String kindleUnpackScript = "/opt/homeread/tools/kindleunpack.py";
        private int timeoutSeconds = 120;
    }

    @Data
    public static class InitAdmin {
        private String username = "admin";
        private String password = "HomeRead@2025";
        private String nickname = "管理员";
    }
}
