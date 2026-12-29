package ma.enset.nova;

import java.io.IOException;
import java.time.Clock;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.net.InetAddress;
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
    private final byte[] proxySecret;
    static final String DENIED = RequestAudit.class.getName()+".denied";
    private static final String CLIENT = RequestAudit.class.getName()+".client";

    RequestAudit(JdbcTemplate db,Rates rates,int loginLimit,String secret) {
        proxySecret=secret.getBytes(StandardCharsets.UTF_8);
        if (proxySecret.length<32) throw new IllegalArgumentException("Secret de proxy trop court");
        this.db=db;
        this.rates=rates;
        this.loginLimit=loginLimit;
    }

    private String address(HttpServletRequest request) {
        String proof=request.getHeader("X-Nova-Proxy");
        String ip=request.getHeader("X-Nova-Client");
        if (proof!=null && ip!=null && ip.length()<=45 && ip.matches("[a-fA-F0-9:.]+")
                && MessageDigest.isEqual(proxySecret,proof.getBytes(StandardCharsets.UTF_8))) {
            try { return InetAddress.getByName(ip).getHostAddress(); }
            catch (java.net.UnknownHostException ignored) { /* Utiliser la connexion directe. */ }
        }
        return request.getRemoteAddr();
    }

    static String client(HttpServletRequest request) {
        return (String)request.getAttribute(CLIENT);
    }

    static final class Rates {
        private final Clock clock;
        private final Map<String,Integer> counters=new HashMap<>();
        private long minute;
        private final Map<String,Window> refusals=new HashMap<>();
        private static final long FIVE_MINUTES=300_000L;
        private static final class Window {
            final Deque<Long> times=new ArrayDeque<>();
            long nextAlert;
        }

        synchronized boolean refused(String subject) {
            long now=clock.millis(), cutoff=now-FIVE_MINUTES;
            refusals.values().removeIf(w->w.times.getLast()<=cutoff);
            if (refusals.size()>=4096 && !refusals.containsKey(subject)) return false;
            var window=refusals.computeIfAbsent(subject,k->new Window());
            var times=window.times;
            while (!times.isEmpty() && times.getFirst()<=cutoff) times.removeFirst();
            times.addLast(now);
            if (times.size()>10) times.removeFirst();
            if (times.size()<10 || now<window.nextAlert) return false;
            window.nextAlert=now+FIVE_MINUTES;
            return true;
        }

        Rates(Clock clock) { this.clock=clock; }

        synchronized void reset() {
            refusals.clear();
            resetMinute();
        }

        private void resetMinute() {
            counters.clear();
            minute=clock.millis()/60000;
        }

        synchronized boolean allow(String key,int max) {
            if (clock.millis()/60000!=minute) resetMinute();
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
            String client=address(request);
            request.setAttribute(CLIENT,client);
            boolean login=path.equals("/api/auth/login") && method.equals("POST");
            long max=path.equals("/api/documents") ? 3*1024*1024 : 16384;
            if (!rates.allow("ip:"+client,240) ||
                (login && !rates.allow("login:"+client,loginLimit))) {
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
                boolean denied=(status>=400 && status<500) || Boolean.TRUE.equals(request.getAttribute(DENIED));
                String subject=auth instanceof JwtAuthenticationToken ? "account:"+actor : "client:"+client(request);
                if (denied && rates.refused(subject))
                    db.update("insert into audit(actor,event) values (?,'ALERTE')",actor);
            } catch (org.springframework.dao.DataAccessException ex) {
                logger.warn("Journal indisponible, statut HTTP "+status);
            }
        }
    }
}
