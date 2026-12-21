package overskam.projectM;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Tests relay the outbox themselves, otherwise contexts that share the database steal each other's messages
@TestPropertySource(properties = "app.outbox.poll-interval=1h")
public abstract class AbstractIntegrationTest {
    
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7");
    
    @ServiceConnection
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);
    
    static {
        Startables.deepStart(postgres, mongo, redis).join();
    }
}
