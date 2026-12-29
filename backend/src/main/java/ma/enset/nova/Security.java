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
    private final RequestAudit.Rates rates;
    private final java.time.Clock clock;

    @Bean static RequestAudit.Rates requestRates(java.time.Clock clock) {
        return new RequestAudit.Rates(clock);
    }

    Security(java.time.Clock clock,RequestAudit.Rates rates) {
        this.clock=clock;
        this.rates=rates;
    }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler) {
                if (request.getQueryString()!=null) {
                    response.setStatus(400);
                    return false;
                }
                var user=request.getUserPrincipal();
                if (user==null) return true;
                String path=RequestAudit.route(request);
                int max=switch(path) {
                    case "/api/chat" -> 20;
                    case "/api/documents" -> request.getMethod().equals("POST")?5:60;
                    default -> 60;
                };
                if (rates.allow(user.getName()+" "+request.getMethod()+" "+path,max)) return true;
                response.setStatus(429);
                response.setHeader("Retry-After","60");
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
            var invalid=OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
            if (jwt.getExpiresAt()==null || !jwt.getExpiresAt().isAfter(clock.instant()) ||
                    jwt.getId()==null || jwt.getSubject()==null) return invalid;
            UUID login;
            try { login=UUID.fromString(jwt.getId()); } catch (IllegalArgumentException ex) { return invalid; }
            boolean found=Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from logins l join accounts a on a.id=l.account_id
                where l.id=? and a.id=? and a.role=? and l.expires_at>now())
                """,Boolean.class,login,jwt.getSubject(),jwt.getClaimAsString("role")));
            return found ? OAuth2TokenValidatorResult.success() : invalid;
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer("novacart-v3"), active));
        return decoder;
    }

    @Bean SecurityFilterChain chain(HttpSecurity http,JdbcTemplate db,
            @Value("${nova.login-limit:15}") int loginLimit, @Value("${PROXY_SECRET}") String proxySecret) throws Exception {
        // Seul Next.js lit le cookie. Spring reçoit une autorisation Bearer explicite.
        return http.csrf(c -> c.ignoringRequestMatchers("/api/auth/login"))
            .addFilterBefore(new RequestAudit(db,rates,loginLimit,proxySecret),org.springframework.security.web.csrf.CsrfFilter.class)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers("/api/auth/login", "/actuator/health").permitAll()
                .requestMatchers("/api/**").authenticated().anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> {}).authenticationEntryPoint((req,res,e)->res.setStatus(401))).build();
    }
}
