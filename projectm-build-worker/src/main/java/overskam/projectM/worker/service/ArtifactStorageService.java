package overskam.projectM.worker.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ArtifactStorageService {
    private final S3Client s3Client;
    
    @Value("${app.storage.bucket}")
    private String bucket;
    
    /**
     * Every attempt writes to its own key, so discarding a late attempt cannot delete the artifact
     * of the one that won.
     */
    public String saveJar(UUID buildId, int attempt, byte[] jarBytes) {
        String key = "builds/" + buildId + "/" + attempt + "/plugin.jar";
        
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType("application/java-archive")
                        .build(),
                RequestBody.fromBytes(jarBytes)
        );
        
        return key;
    }
    
    public void deleteByKey(String artifactKey) {
        s3Client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(bucket)
                        .key(artifactKey)
                        .build()
        );
    }
}