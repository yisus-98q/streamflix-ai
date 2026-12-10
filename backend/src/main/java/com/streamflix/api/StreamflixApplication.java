package com.streamflix.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class StreamflixApplication {
    public static void main(String[] args) {
        SpringApplication.run(StreamflixApplication.class, args);
    }
}
