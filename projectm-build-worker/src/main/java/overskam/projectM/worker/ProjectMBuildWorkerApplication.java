package overskam.projectM.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import overskam.projectM.common.config.RabbitTopologyConfig;
import overskam.projectM.common.model.PluginBuild;

@SpringBootApplication
@ConfigurationPropertiesScan
@Import(RabbitTopologyConfig.class)
@EntityScan(basePackageClasses = PluginBuild.class)
public class ProjectMBuildWorkerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProjectMBuildWorkerApplication.class, args);
    }
}