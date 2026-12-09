package com.swyp.vs;

import org.springframework.boot.SpringApplication;

public class TestVsApplication {

    public static void main(String[] args) {
        SpringApplication.from(VsApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
