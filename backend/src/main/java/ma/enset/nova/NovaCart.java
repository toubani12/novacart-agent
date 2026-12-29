package ma.enset.nova;

import java.time.Clock;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
public class NovaCart {
    public static void main(String[] args) {
        SpringApplication.run(NovaCart.class, args);
    }

    @Bean Clock clock() { return Clock.systemUTC(); }
}

@RestControllerAdvice
class Errors {
    @ExceptionHandler(Policy.Denied.class)
    ResponseEntity<?> denied() {
        return ResponseEntity.status(403).body(Map.of("error","Opération refusée."));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", String.valueOf(e.getReason())));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ResponseEntity<?> oversized() {
        return ResponseEntity.status(413).body(Map.of("error","Fichier limité à 2 Mo"));
    }

    @ExceptionHandler({org.springframework.web.ErrorResponseException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class,
        org.springframework.web.multipart.MultipartException.class,
        org.springframework.web.bind.ServletRequestBindingException.class,
        org.springframework.beans.TypeMismatchException.class,
        org.springframework.web.multipart.support.MissingServletRequestPartException.class,
        org.springframework.web.HttpMediaTypeNotSupportedException.class})
    ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("error","Requête invalide"));
    }

    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
        org.springframework.web.servlet.NoHandlerFoundException.class})
    ResponseEntity<?> missing() {
        return ResponseEntity.status(404).body(Map.of("error","Route introuvable"));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<?> method(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(405).headers(ex.getHeaders()).body(Map.of("error","Méthode non autorisée"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected() {
        return ResponseEntity.status(500).body(Map.of("error","Requête impossible"));
    }

    @ExceptionHandler({org.springframework.dao.DataAccessException.class, IllegalStateException.class})
    ResponseEntity<?> unavailable() {
        return ResponseEntity.status(503).body(Map.of("error", "Service momentanément indisponible"));
    }
}
