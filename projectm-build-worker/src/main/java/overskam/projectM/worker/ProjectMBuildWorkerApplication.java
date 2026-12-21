package overskam.projectM.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import overskam.projectM.common.model.PluginBuild;

@SpringBootApplication
@EntityScan(basePackageClasses = PluginBuild.class)
public class ProjectMBuildWorkerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProjectMBuildWorkerApplication.class, args);
    }
}