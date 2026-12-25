package overskam.projectM.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;
import overskam.projectM.config.ProjectLimits;
import overskam.projectM.dto.ApiResponse;
import overskam.projectM.enums.ErrorCode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/**
 * Tomcat does not limit JSON bodies, so without this one request could fill the heap.
 */
@Component
public class RequestSizeFilter extends OncePerRequestFilter {
    // Room for what surrounds the project itself, such as the request envelope
    private static final DataSize OVERHEAD = DataSize.ofKilobytes(64);
    
    private final long maxBytes;
    private final ObjectMapper objectMapper;
    
    public RequestSizeFilter(ProjectLimits limits, ObjectMapper objectMapper) {
        this.maxBytes = limits.projectSize().toBytes() + OVERHEAD.toBytes();
        this.objectMapper = objectMapper;
    }
    
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > maxBytes) {
            response.setStatus(HttpStatus.CONTENT_TOO_LARGE.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getWriter(), ApiResponse.error(ErrorCode.TOO_LARGE, "Request is too large"));
            return;
        }
        
        // A chunked request does not announce its length, so its bytes are counted while they are read
        chain.doFilter(request.getContentLengthLong() < 0 ? new LimitedRequest(request) : request, response);
    }
    
    private class LimitedRequest extends HttpServletRequestWrapper {
        private ServletInputStream limited;
        
        LimitedRequest(HttpServletRequest request) {
            super(request);
        }
        
        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (limited == null)
                limited = new LimitedInputStream(super.getInputStream());
            return limited;
        }
    }
    
    private class LimitedInputStream extends ServletInputStream {
        private final ServletInputStream source;
        private long read;
        
        LimitedInputStream(ServletInputStream source) {
            this.source = source;
        }
        
        @Override
        public int read() throws IOException {
            int value = source.read();
            count(value == -1 ? 0 : 1);
            return value;
        }
        
        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = source.read(buffer, offset, length);
            count(Math.max(count, 0));
            return count;
        }
        
        private void count(int bytes) throws IOException {
            read += bytes;
            if (read > maxBytes)
                throw new IOException("Request is too large");
        }
        
        @Override
        public boolean isFinished() {
            return source.isFinished();
        }
        
        @Override
        public boolean isReady() {
            return source.isReady();
        }
        
        @Override
        public void setReadListener(ReadListener listener) {
            source.setReadListener(listener);
        }
    }
}
