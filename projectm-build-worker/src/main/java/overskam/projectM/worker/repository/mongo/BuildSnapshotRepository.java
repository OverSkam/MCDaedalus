package overskam.projectM.worker.repository.mongo;

import org.springframework.data.mongodb.repository.MongoRepository;
import overskam.projectM.common.model.BuildSnapshot;

import java.util.UUID;

public interface BuildSnapshotRepository extends MongoRepository<BuildSnapshot, UUID> {
}
