package overskam.projectM.filter;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;
import overskam.projectM.config.ProjectLimits;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class RequestSizeFilterTest {
    
    // The filter adds 64 KB for the envelope
    private static final int LIMIT = 65 * 1024;
    
    private final RequestSizeFilter filter = new RequestSizeFilter(
            new ProjectLimits(1, DataSize.ofKilobytes(1)), JsonMapper.builder().build());
    
    @Test
    @DisplayName("Answers 413 without reading a request that announces too much")
    void refusesLargeRequest() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        
        filter.doFilter(request(LIMIT + 1, false), response, chain);
        
        assertEquals(413, response.getStatus());
        assertNull(chain.getRequest());
    }
    
    @Test
    @DisplayName("Stops reading a chunked request at the limit")
    void stopsReadingChunkedRequest() throws Exception {
        HttpServletRequest tooLarge = pass(request(LIMIT + 1, true));
        HttpServletRequest allowed = pass(request(LIMIT, true));
        
        assertThrows(IOException.class, () -> tooLarge.getInputStream().readAllBytes());
        assertEquals(LIMIT, allowed.getInputStream().readAllBytes().length);
    }
    
    private HttpServletRequest pass(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }
    
    private static MockHttpServletRequest request(int size, boolean chunked) {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/v1/projects/abc123/data") {
            @Override
            public long getContentLengthLong() {
                return chunked ? -1 : super.getContentLengthLong();
            }
        };
        request.setContent(new byte[size]);
        return request;
    }
}
