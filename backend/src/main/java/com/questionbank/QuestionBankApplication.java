package com.questionbank;

import java.util.Arrays;

import com.questionbank.user.bootstrap.AdminBootstrapCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class QuestionBankApplication {

    public static void main(String[] args) {
        if (Arrays.asList(args).contains("--bootstrap-admin")) {
            System.exit(AdminBootstrapCommand.run(args));
            return;
        }
        SpringApplication.run(QuestionBankApplication.class, args);
    }
}
