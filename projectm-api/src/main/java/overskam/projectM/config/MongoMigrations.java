package overskam.projectM.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import overskam.projectM.common.model.BuildSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Liquibase owns the Postgres schema; this is its small counterpart for Mongo. A step runs once, in
 * order, before the application accepts requests. Never edit a released step, add a new one.
 * Steps have to be safe to repeat: a crash can happen after the change but before the record of it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MongoMigrations {
    static final String HISTORY = "schema_migrations";
    private static final String PROJECTS = "projects";
    
    private final MongoTemplate mongo;
    
    private static Map<String, Consumer<MongoTemplate>> steps() {
        Map<String, Consumer<MongoTemplate>> steps = new LinkedHashMap<>();
        steps.put("001-project-indexes", MongoMigrations::createProjectIndexes);
        steps.put("002-project-revision", MongoMigrations::addProjectRevision);
        steps.put("003-build-snapshot-ttl", MongoMigrations::createSnapshotTtl);
        return steps;
    }
    
    @PostConstruct
    public void run() {
        steps().forEach((id, step) -> {
            if (mongo.findById(id, Document.class, HISTORY) != null)
                return;
            step.accept(mongo);
            mongo.save(new Document("_id", id).append("appliedAt", Instant.now()), HISTORY);
            log.info("Mongo migration {} was applied", id);
        });
    }
    
    // Same names and keys as the annotations created before, so existing databases are left untouched
    private static void createProjectIndexes(MongoTemplate mongo) {
        mongo.indexOps(PROJECTS).createIndex(new Index()
                .on("ownerId", Sort.Direction.ASC).on("name", Sort.Direction.ASC).named("idx_owner_name"));
        mongo.indexOps(PROJECTS).createIndex(new Index()
                .on("ownerId", Sort.Direction.ASC).on("lastModifiedAt", Sort.Direction.DESC).named("idx_owner_updated"));
    }
    
    // Spring Data takes a document without a version for a new one and would try to insert it again
    private static void addProjectRevision(MongoTemplate mongo) {
        mongo.updateMulti(Query.query(Criteria.where("revision").exists(false)), Update.update("revision", 0L), PROJECTS);
    }
    
    // The worker removes a snapshot after the build. This collects those of builds that never finished
    private static void createSnapshotTtl(MongoTemplate mongo) {
        mongo.indexOps(BuildSnapshot.COLLECTION).createIndex(new Index()
                .on("createdAt", Sort.Direction.ASC).expire(Duration.ofDays(1)).named("idx_snapshot_ttl"));
    }
}
