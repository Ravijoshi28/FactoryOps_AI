package practice.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class DiagnosisServiceTokenFilterTest {
    @AfterEach
    void clearContext() { SecurityContextHolder.clearContext(); }

    @Test
    void validServiceTokenAuthenticatesOnlyInternalDiagnosisRoute() throws Exception {
        var filter = new DiagnosisServiceTokenFilter("private-test-token");
        var request = new MockHttpServletRequest("GET", "/api/v1/internal/diagnosis/incidents/1/context");
        request.addHeader("X-Service-Token", "private-test-token");
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertTrue(SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_DIAGNOSIS_SERVICE")));
    }

    @Test
    void invalidTokenAndUserRoutesDoNotGainServiceAuthority() throws Exception {
        var filter = new DiagnosisServiceTokenFilter("private-test-token");
        var denied = new MockHttpServletRequest("GET", "/api/v1/internal/diagnosis/incidents/1/context");
        denied.addHeader("X-Service-Token", "wrong-token");
        filter.doFilter(denied, new MockHttpServletResponse(), new MockFilterChain());
        assertFalse(SecurityContextHolder.getContext().getAuthentication() != null);

        SecurityContextHolder.clearContext();
        var userRoute = new MockHttpServletRequest("GET", "/api/v1/incidents/1/diagnosis");
        userRoute.addHeader("X-Service-Token", "private-test-token");
        filter.doFilter(userRoute, new MockHttpServletResponse(), new MockFilterChain());
        assertFalse(SecurityContextHolder.getContext().getAuthentication() != null);
    }
}
