package com.notify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class NotifyBackendApplication {

    public static void main(String[] args) {
        try {
            SpringApplication.run(NotifyBackendApplication.class, args);
        } catch (RuntimeException startupFailure) {
            if (isDevToolsRestart(startupFailure)) {
                // DevTools stops this first launch on purpose and runs the app again in a
                // new thread. Let its handler take the exception so the restarted app keeps running.
                throw startupFailure;
            }
            // Boot already logs the failure. DevTools' restart launcher otherwise
            // swallows it and can report exit 0 to an IDE or Maven launch.
            System.exit(1);
        }
    }

    private static boolean isDevToolsRestart(RuntimeException exception) {
        return exception.getClass().getName()
                .equals("org.springframework.boot.devtools.restart.SilentExitExceptionHandler$SilentExitException");
    }

}
