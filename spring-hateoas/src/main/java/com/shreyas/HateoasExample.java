package com.shreyas;

import com.shreyas.entity.User;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.hateoas.config.EnableHypermediaSupport;

@SpringBootApplication
public class HateoasExample {
    public static void main(String[] args) {
        SpringApplication.run(HateoasExample.class, args);
    }


    @Bean
    public User getUser() {
        return new User(
                "12345",
                "Shreyas",
                "UNVERIFIED"
        );
    }
}