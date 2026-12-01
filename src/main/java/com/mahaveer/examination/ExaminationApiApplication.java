package com.mahaveer.examination;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class ExaminationApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(ExaminationApiApplication.class, args);
	}

}
