package ma.enset.nova;

import java.io.IOException;
import java.time.Clock;
import java.util.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Placé avant l'authentification pour compter et journaliser aussi les requêtes rejetées. */
final class RequestAudit extends OncePerRequestFilter {
    private static final Set<String> ROUTES=Set.of(
        "/api/orders","/api/favorites","/api/seller/products","/api/seller/sales","/api/dashboard","/api/orders/return","/api/seller/ship",
        "/api/orders/detail",
        "/api/cart","/api/cart/remove","/api/checkout",
        "/api/auth/login","/api/auth/logout","/api/session",
        "/api/sessions","/api/chat","/api/catalog","/api/audit","/api/documents");
    private final JdbcTemplate db;
    private final Rates rates;
    private final int loginLimit;

    RequestAudit(JdbcTemplate db,Rates rates,int loginLimit) {
        this.db=db;
        this.rates=rates;
        this.loginLimit=loginLimit;
    }

    static final class Rates {
        private final Clock clock;
        private final Map<String,Integer> counters=new HashMap<>();
        private long minute;

        Rates(Clock clock) { this.clock=clock; }

        synchronized void reset() {
            counters.clear();
            minute=clock.millis()/60000;
        }

        synchronized boolean allow(String key,int max) {
            if (clock.millis()/60000!=minute) reset();
            if (counters.size()>=4096 && !counters.containsKey(key)) return false;
            return counters.merge(key,1,Integer::sum)<=max;
        }
    }

    static String route(HttpServletRequest request) {
        String uri=request.getRequestURI();
        if (ROUTES.contains(uri)) return uri;
        return uri.startsWith("/api/actions/") ? "/api/actions/confirm" : "Autre";
    }

    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().equals("/actuator/health") && request.getMethod().equals("GET");
    }

    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException,IOException {
        String path=route(request);
        String method=Set.of("GET","POST").contains(request.getMethod())?request.getMethod():"Autre";
        boolean complete=false;
        try {
            boolean login=path.equals("/api/auth/login");
            long max=path.equals("/api/documents") ? 3*1024*1024 : 16384;
            if (!rates.allow("ip:"+request.getRemoteAddr(),240) ||
                (login && !rates.allow("login:"+request.getRemoteAddr(),loginLimit))) {
                response.setStatus(429);
                response.setHeader("Retry-After","60");
            } else if ("POST".equals(method) && (request.getContentLengthLong()>max ||
                    request.getHeader("Transfer-Encoding")!=null)) {
                response.setStatus(413);
            } else {
                chain.doFilter(request,response);
            }
            complete=true;
        } finally {
            var auth=SecurityContextHolder.getContext().getAuthentication();
            String actor=auth instanceof JwtAuthenticationToken jwt ? jwt.getToken().getSubject() : "Anonyme";
            int status=complete?response.getStatus():500;
            String event=(status>=400?"Refus ":"")+method+" "+path+" "+status;
            try {
                db.update("insert into audit(actor,event) values (?,?)",actor,event);
            } catch (org.springframework.dao.DataAccessException ex) {
                logger.warn("Journal indisponible, statut HTTP "+status);
            }
        }
    }
}
