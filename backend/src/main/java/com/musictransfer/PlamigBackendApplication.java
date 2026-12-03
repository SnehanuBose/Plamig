package com.musictransfer;

import com.musictransfer.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class PlamigBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlamigBackendApplication.class, args);
    }
}
