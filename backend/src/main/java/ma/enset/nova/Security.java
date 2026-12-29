package ma.enset.nova;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.*;

@Configuration
class Security implements WebMvcConfigurer {
    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler) {
                if (request.getQueryString()==null) return true;
                response.setStatus(400);
                return false;
            }
        }).addPathPatterns("/api/**");
    }

    @Bean SecretKey key(@Value("${JWT_SECRET}") String secret) {
        var bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) throw new IllegalStateException("Secret de signature trop court");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean JwtEncoder encoder(SecretKey key) {
        return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean JwtDecoder decoder(SecretKey key, JdbcTemplate db) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> active = jwt -> {
            boolean found = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from logins where id=? and account_id=? and expires_at>now())
                """, Boolean.class, UUID.fromString(jwt.getId()), jwt.getSubject()));
            return found ? OAuth2TokenValidatorResult.success() :
                OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer("novacart-v2"), active));
        return decoder;
    }

    @Bean SecurityFilterChain chain(HttpSecurity http) throws Exception {
        // Seul Next.js lit le cookie. Spring reçoit une autorisation Bearer explicite.
        return http.csrf(c -> c.ignoringRequestMatchers("/api/auth/login"))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers("/api/auth/login", "/actuator/health").permitAll()
                .requestMatchers("/api/**").authenticated().anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> {})).build();
    }
}
