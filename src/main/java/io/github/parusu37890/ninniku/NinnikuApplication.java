package io.github.parusu37890.ninniku;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NinnikuApplication {

	public static void main(String[] args) {
		SpringApplication.run(NinnikuApplication.class, args);
	}

}
