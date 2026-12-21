package overskam.projectM.config;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import overskam.projectM.AbstractIntegrationTest;
import overskam.projectM.common.model.Project;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataMongoTest(properties = "spring.mongodb.database=migrations")
class MongoMigrationsTest extends AbstractIntegrationTest {
    
    @Autowired
    private MongoTemplate mongo;
    
    @BeforeEach
    void clean() {
        mongo.dropCollection("projects");
        mongo.dropCollection(MongoMigrations.HISTORY);
    }
    
    @Test
    @DisplayName("Creates the project indexes and does not mind running again")
    void createsIndexesOnce() {
        new MongoMigrations(mongo).run();
        new MongoMigrations(mongo).run();
        
        List<String> names = mongo.indexOps("projects").getIndexInfo().stream().map(IndexInfo::getName).toList();
        assertTrue(names.containsAll(List.of("idx_owner_name", "idx_owner_updated")), names.toString());
    }
    
    @Test
    @DisplayName("Lets a project saved before revisions existed be saved again")
    void addsRevisionToOldProjects() {
        mongo.getCollection("projects").insertOne(new Document("name", "old"));
        
        new MongoMigrations(mongo).run();
        
        Project project = mongo.findAll(Project.class).getFirst();
        assertEquals(0, project.getRevision());
        project.setName("renamed");
        mongo.save(project);
        assertEquals("renamed", mongo.findAll(Project.class).getFirst().getName());
        assertEquals(1, mongo.findAll(Project.class).size());
    }
    
    @Test
    @DisplayName("Accepts the indexes that the annotations created in existing databases")
    void acceptsExistingIndexes() {
        mongo.getCollection("projects").createIndex(new Document("ownerId", 1).append("name", 1),
                new com.mongodb.client.model.IndexOptions().name("idx_owner_name"));
        mongo.getCollection("projects").createIndex(new Document("ownerId", 1).append("lastModifiedAt", -1),
                new com.mongodb.client.model.IndexOptions().name("idx_owner_updated"));
        
        assertDoesNotThrow(() -> new MongoMigrations(mongo).run());
    }
}
