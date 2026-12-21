package overskam.projectM;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ProjectMApplication {

	public static void main(String[] args) {
		SpringApplication.run(ProjectMApplication.class, args);
	}

}
