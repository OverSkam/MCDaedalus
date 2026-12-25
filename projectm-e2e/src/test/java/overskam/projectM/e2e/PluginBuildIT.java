package overskam.projectM.e2e;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.lifecycle.Startables;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The way of a user from an empty account to a downloaded plugin. Both applications run from their
 * real Docker images, so packaging, Dockerfiles and the compiler process are covered as well.
 */
class PluginBuildIT {
    private static final String PASSWORD = "longPassword";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    
    private static final Network network = Network.newNetwork();
    
    private static final GenericContainer<?> postgres = service("postgres:17-alpine", "postgres")
            .withEnv("POSTGRES_PASSWORD", "e2e")
            // The image starts the server twice, the first time only to set it up
            .waitingFor(Wait.forLogMessage(".*ready to accept connections.*", 2));
    private static final GenericContainer<?> mongo = service("mongo:7", "mongo")
            .withEnv("MONGO_INITDB_ROOT_USERNAME", "projectm")
            .withEnv("MONGO_INITDB_ROOT_PASSWORD", "e2e")
            .waitingFor(Wait.forLogMessage(".*Waiting for connections.*", 2));
    private static final GenericContainer<?> redis = service("redis:7-alpine", "redis")
            .withExposedPorts(6379);
    private static final GenericContainer<?> rabbitmq = service("rabbitmq:4.4-management", "rabbitmq")
            .withEnv("RABBITMQ_DEFAULT_USER", "projectm")
            .withEnv("RABBITMQ_DEFAULT_PASS", "e2e")
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1));
    private static final GenericContainer<?> storage = service("adobe/s3mock:5.2.0", "storage")
            .withExposedPorts(9090)
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", "projectm-artifacts");
    private static final GenericContainer<?> mail = service("axllent/mailpit:v1.27", "mail")
            .withExposedPorts(8025)
            .withEnv("MP_SMTP_AUTH_ACCEPT_ANY", "true")
            .withEnv("MP_SMTP_AUTH_ALLOW_INSECURE", "true");
    
    private static GenericContainer<?> api;
    private static GenericContainer<?> worker;
    
    private String token;
    
    @BeforeAll
    static void start() {
        Startables.deepStart(postgres, mongo, redis, rabbitmq, storage, mail).join();
        
        api = application("projectm-api")
                .withExposedPorts(8080)
                .withEnv("SPRING_PROFILES_ACTIVE", "local")
                .withEnv("JWT_TOKEN_SECRET", "dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw")
                .withEnv("REDIS_HOST", "redis")
                .withEnv("MAILTRAP_HOST", "mail")
                .withEnv("MAILTRAP_PORT", "1025")
                .withEnv("MAILTRAP_USERNAME", "e2e")
                .withEnv("MAILTRAP_PASSWORD", "e2e")
                // Ends up in the download link, so it has to be the address outside of the network
                .withEnv("S3_PUBLIC_ENDPOINT", address(storage, 9090))
                .waitingFor(Wait.forHttp("/actuator/health").withStartupTimeout(Duration.ofMinutes(3)));
        api.start();
        
        // After the API, which owns the migrations
        worker = application("projectm-build-worker")
                .withEnv("S3_ENDPOINT", "http://storage:9090")
                .waitingFor(Wait.forLogMessage(".*Started ProjectMBuildWorkerApplication.*", 1)
                        .withStartupTimeout(Duration.ofMinutes(3)));
        worker.start();
    }
    
    @AfterAll
    static void stop() {
        Stream.of(worker, api, mail, storage, rabbitmq, redis, mongo, postgres)
                .filter(container -> container != null)
                .forEach(GenericContainer::stop);
        network.close();
    }
    
    @Test
    @DisplayName("Registers, builds a plugin and downloads the JAR")
    void buildsPlugin() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        call("POST", "/auth/register", Map.of("email", email, "password", PASSWORD));
        call("GET", "/auth/verify?token=" + tokenFromMail(email), null);
        token = call("POST", "/auth/login", Map.of("email", email, "password", PASSWORD)).get("token").asString();
        
        String project = "/projects/" + call("POST", "/projects", Map.of("name", "FirstPlugin")).get("id").asString();
        long revision = call("PUT", project + "/data", Map.of("projectData", document())).get("revision").asLong();
        
        String build = project + "/builds/" + call("POST", project + "/compile", null).get("buildId").asString();
        // Must not get into the plugin that is being built
        call("PATCH", project + "/metadata", Map.of("name", "Renamed"));
        
        JsonNode finished = await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1))
                .until(() -> call("GET", build, null), answer -> !answer.get("finishedAt").isNull());
        assertEquals("SUCCESS", finished.get("status").asString(), finished::toString);
        assertEquals(revision, finished.get("projectRevision").asLong());
        
        String url = call("GET", build + "/artifact", null).get("url").asString();
        HttpResponse<byte[]> download = HTTP.send(
                HttpRequest.newBuilder(URI.create(url)).build(), BodyHandlers.ofByteArray());
        assertEquals(200, download.statusCode());
        
        Map<String, String> files = unpack(download.body());
        assertTrue(files.get("plugin.yml").contains("FirstPlugin"), files.get("plugin.yml"));
        assertTrue(files.values().stream().anyMatch(file -> file.contains("Hello from the end-to-end test")));
    }
    
    @Test
    @DisplayName("Keeps the credentials of the worker away from other processes of its user")
    void hidesWorkerCredentials() throws Exception {
        ExecResult result = worker.execInContainer("sh", "-c", "cat /proc/1/environ");
        
        assertNotEquals(0, result.getExitCode());
        assertEquals("", result.getStdout());
    }
    
    private static GenericContainer<?> service(String image, String name) {
        return new GenericContainer<>(image).withNetwork(network).withNetworkAliases(name);
    }
    
    private static GenericContainer<?> application(String module) {
        return new GenericContainer<>(new ImageFromDockerfile().withFileFromPath(".", Path.of("..", module)))
                .withNetwork(network)
                .withEnv("DB_URL", "jdbc:postgresql://postgres:5432/postgres?currentSchema=public")
                .withEnv("DB_PASSWORD", "e2e")
                .withEnv("MONGODB_URI", "mongodb://projectm:e2e@mongo:27017/projectm?authSource=admin")
                .withEnv("RABBITMQ_HOST", "rabbitmq")
                .withEnv("RABBITMQ_PASSWORD", "e2e")
                // Shows why an application did not start or a build failed
                .withLogConsumer(frame -> System.out.print("[" + module + "] " + frame.getUtf8String()));
    }
    
    private static String address(GenericContainer<?> container, int port) {
        return "http://" + container.getHost() + ":" + container.getMappedPort(port);
    }
    
    private JsonNode call(String method, String path, Object body) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address(api, 8080) + "/api/v1" + path))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? BodyPublishers.noBody()
                        : BodyPublishers.ofString(JSON.writeValueAsString(body)));
        if (token != null)
            request.header("Authorization", "Bearer " + token);
        
        HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), () -> method + " " + path + ": " + response.body());
        return JSON.readTree(response.body()).get("data");
    }
    
    private static String tokenFromMail(String email) {
        Pattern link = Pattern.compile("/verify\\?token=([\\w-]+)");
        URI newest = URI.create(address(mail, 8025) + "/view/latest.txt?query=to:" + email);
        
        return await().atMost(Duration.ofSeconds(30)).until(() -> {
            String text = HTTP.send(HttpRequest.newBuilder(newest).build(), BodyHandlers.ofString()).body();
            Matcher matcher = link.matcher(text);
            return matcher.find() ? matcher.group(1) : null;
        }, found -> found != null);
    }
    
    private static JsonNode document() throws IOException {
        try (InputStream file = PluginBuildIT.class.getResourceAsStream("/broadcast-plugin.json")) {
            return JSON.readTree(file);
        }
    }
    
    private static Map<String, String> unpack(byte[] jar) throws IOException {
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1));
        }
        return files;
    }
}
