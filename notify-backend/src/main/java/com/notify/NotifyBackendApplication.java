package com.notify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class NotifyBackendApplication {

    public static void main(String[] args) {
        try {
            SpringApplication.run(NotifyBackendApplication.class, args);
        } catch (RuntimeException startupFailure) {
            // Boot already logs the failure. DevTools' restart launcher otherwise
            // swallows it and can report exit 0 to an IDE or Maven launch.
            System.exit(1);
        }
    }

}
