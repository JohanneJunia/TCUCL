package tcucl.back_tcucl.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import static tcucl.back_tcucl.Constante.ERREUR_AUTHENTIFICATION;
import tcucl.back_tcucl.exceptionPersonnalisee.EmailDejaPrisException;
import tcucl.back_tcucl.exceptionPersonnalisee.EntiteDejaExistantAvecNomTypeException;
import tcucl.back_tcucl.exceptionPersonnalisee.MauvaisAncienMdpException;
import tcucl.back_tcucl.exceptionPersonnalisee.MauvaisIdentifiantsException;
import tcucl.back_tcucl.exceptionPersonnalisee.PasswordPolicyException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordRateLimitException;
import tcucl.back_tcucl.exceptionPersonnalisee.TropDeTentativesConnexionException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordTokenExpiredException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordTokenInvalidException;
import tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException;
import tcucl.back_tcucl.exceptionPersonnalisee.ValidationCustomException;
import tcucl.back_tcucl.exceptionPersonnalisee.VoyageDejaExistantException;

@RestControllerAdvice
public class GestionnaireErreurController {

    //Entité / Utilisateur / Onglet / Element (onglet contenant une liste d'éléments)
    @ExceptionHandler(NonTrouveGeneralCustomException.class)
    public ResponseEntity<String> handleNonTrouveCustomException(NonTrouveGeneralCustomException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ex.getMessage());
    }

    //Inscription
    @ExceptionHandler(EmailDejaPrisException.class)
    public ResponseEntity<String> handleEmailDejaPrisException(EmailDejaPrisException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }

    @ExceptionHandler(EntiteDejaExistantAvecNomTypeException.class)
    public ResponseEntity<String> handleEntiteDejaExistantAvecNomTypeException(EntiteDejaExistantAvecNomTypeException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }

    // Ajout d'un voyage vers une destination déjà existante
    // (ce n'est pas censé arriver car usage d'un patch dasn ce cas)
    @ExceptionHandler(VoyageDejaExistantException.class)
    public ResponseEntity<String> handleEntiteDejaExistantAvecNomTypeException(VoyageDejaExistantException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }

    //Changement de mot de passe
    @ExceptionHandler(MauvaisAncienMdpException.class)
    public ResponseEntity<String> handleMauvaisAncienMdpException(MauvaisAncienMdpException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.getMessage());
    }

    //Connexion
    @ExceptionHandler(MauvaisIdentifiantsException.class)
    public ResponseEntity<String> handleMauvaisIdentifiantException(MauvaisIdentifiantsException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.getMessage());
    }

    @ExceptionHandler({ResetPasswordTokenInvalidException.class, ResetPasswordTokenExpiredException.class, PasswordPolicyException.class})
    public ResponseEntity<String> handleResetPasswordBadRequest(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ex.getMessage());
    }

    @ExceptionHandler(TropDeTentativesConnexionException.class)
    public ResponseEntity<String> handleTropDeTentativesConnexion(TropDeTentativesConnexionException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(org.springframework.http.HttpHeaders.RETRY_AFTER, String.valueOf(ex.getSecondesRestantes()))
                .body(ex.getMessage());
    }

    @ExceptionHandler(ResetPasswordRateLimitException.class)
    public ResponseEntity<String> handleResetPasswordRateLimit(ResetPasswordRateLimitException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ex.getMessage());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<String> handleAuthenticationException(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ERREUR_AUTHENTIFICATION);
    }

    //Validation de Donnée custom (évite une erreur "JPA Transaction" lors d'un save)
    @ExceptionHandler(ValidationCustomException.class)
    public ResponseEntity<String> handleConstraintViolationException(ValidationCustomException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Void> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @ExceptionHandler(tcucl.back_tcucl.exceptionPersonnalisee.FacteurManquantException.class)
    public ResponseEntity<String> handleFacteurManquant(tcucl.back_tcucl.exceptionPersonnalisee.FacteurManquantException ex) {
        return ResponseEntity.unprocessableEntity().body(ex.getMessage());
    }

    @ExceptionHandler(tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException.class)
    public ResponseEntity<String> handleDonneeInvalide(tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    public ResponseEntity<String> handleInvalidInput(Exception ex) {
        return ResponseEntity.badRequest().body("Requête invalide. Vérifiez les données transmises.");
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<String> handleResponseStatus(org.springframework.web.server.ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(ex.getStatusCode().is5xxServerError()
                ? tcucl.back_tcucl.Constante.ERREUR_INTERNE : ex.getReason());
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<String> handleJsonInvalide() {
        return ResponseEntity.badRequest().body("JSON invalide : vérifiez les types et le format des champs.");
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<String> handleValidation(jakarta.validation.ConstraintViolationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getConstraintViolations().stream()
                .map(jakarta.validation.ConstraintViolation::getMessage).distinct()
                .collect(java.util.stream.Collectors.joining("\n")));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleException(Exception ex) {
        // Le détail technique reste côté serveur, sans corps de requête ni jeton.
        org.slf4j.LoggerFactory.getLogger(GestionnaireErreurController.class)
                .error("Erreur interne ({})", ex.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(tcucl.back_tcucl.Constante.ERREUR_INTERNE);
    }
}
