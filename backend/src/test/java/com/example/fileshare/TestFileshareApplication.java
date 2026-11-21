package com.example.fileshare;

import org.springframework.boot.SpringApplication;

public class TestFileshareApplication {

	public static void main(String[] args) {
		SpringApplication.from(FileshareApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
