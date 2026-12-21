package overskam.projectM.filter;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import overskam.projectM.exception.NotFoundException;
import overskam.projectM.model.CustomUserDetails;
import overskam.projectM.service.TokenVersionService;
import overskam.projectM.util.JwtUtil;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JwtFilterTest {
    
    private static final String SECRET = "dGVzdC1zZWNyZXQtZm9yLXVuaXQtdGVzdHMtb25seS0zMi1ieXRlcw";
    private static final String OTHER_SECRET = "b3RoZXItc2VjcmV0LWZvci11bml0LXRlc3RzLW9ubHktMzItYnl0ZXM";
    
    @Mock
    private TokenVersionService tokenVersionService;
    @Mock
    private FilterChain chain;
    
    private final UUID userId = UUID.randomUUID();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }
    
    @Test
    @DisplayName("Authenticates the owner of a valid token")
    void authenticatesValidToken() throws Exception {
        when(tokenVersionService.getCurrentVersion(userId)).thenReturn(3L);
        MockHttpServletRequest request = request("/api/v1/projects", jwt(SECRET).generateToken("a@test.com", userId, 3));
        
        filter().doFilter(request, response, chain);
        
        verify(chain).doFilter(request, response);
        CustomUserDetails principal = (CustomUserDetails)
                SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertEquals(userId, principal.getUser().getId());
        assertEquals("a@test.com", principal.getUsername());
    }
    
    @Test
    @DisplayName("Refuses a token issued before the sessions were revoked")
    void refusesRevokedToken() throws Exception {
        when(tokenVersionService.getCurrentVersion(userId)).thenReturn(4L);
        
        filter().doFilter(request("/api/v1/projects", jwt(SECRET).generateToken("a@test.com", userId, 3)), response, chain);
        
        assertRefused("Token revoked");
    }
    
    @Test
    @DisplayName("Refuses a token whose user no longer exists")
    void refusesTokenOfDeletedUser() throws Exception {
        when(tokenVersionService.getCurrentVersion(userId)).thenThrow(new NotFoundException("User not found"));
        
        filter().doFilter(request("/api/v1/projects", jwt(SECRET).generateToken("a@test.com", userId, 0)), response, chain);
        
        assertRefused("Invalid or expired token");
    }
    
    @Test
    @DisplayName("Refuses a token signed with another key")
    void refusesForgedToken() throws Exception {
        filter().doFilter(request("/api/v1/projects", jwt(OTHER_SECRET).generateToken("a@test.com", userId, 0)), response, chain);
        
        assertRefused("Invalid or expired token");
        verifyNoInteractions(tokenVersionService);
    }
    
    @ParameterizedTest
    @ValueSource(strings = {"", "garbage", "a.b.c"})
    @DisplayName("Refuses something that is not a token")
    void refusesGarbage(String token) throws Exception {
        filter().doFilter(request("/api/v1/auth/logout-all", token), response, chain);
        
        assertRefused("Invalid or expired token");
    }
    
    @Test
    @DisplayName("Does not look at the token on public auth endpoints")
    void skipsPublicAuthEndpoints() throws Exception {
        MockHttpServletRequest request = request("/api/v1/auth/login", "garbage");
        
        filter().doFilter(request, response, chain);
        
        verify(chain).doFilter(request, response);
    }
    
    private void assertRefused(String message) throws Exception {
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains(message));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(chain);
    }
    
    private JwtFilter filter() {
        return new JwtFilter(jwt(SECRET), tokenVersionService, JsonMapper.builder().build());
    }
    
    private static JwtUtil jwt(String secret) {
        return new JwtUtil(secret, Duration.ofMinutes(15));
    }
    
    private static MockHttpServletRequest request(String path, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }
}
