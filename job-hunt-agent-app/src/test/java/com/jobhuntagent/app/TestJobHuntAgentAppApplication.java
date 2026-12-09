package com.jobhuntagent.app;

import org.springframework.boot.SpringApplication;

public class TestJobHuntAgentAppApplication {

	public static void main(String[] args) {
		SpringApplication.from(JobHuntAgentAppApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
