package tcucl.back_tcucl.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tcucl.back_tcucl.dto.*;
import tcucl.back_tcucl.service.AuthentificationService;
import tcucl.back_tcucl.service.PasswordResetService;
import tcucl.back_tcucl.exceptionPersonnalisee.MauvaisIdentifiantsException;
import tcucl.back_tcucl.securite.LimiteTentativesConnexion;

import static tcucl.back_tcucl.Constante.SUPERADMIN_FALSE;
import static tcucl.back_tcucl.Constante.MESSAGE_RESET_PASSWORD_REQUEST;
import static tcucl.back_tcucl.Constante.MESSAGE_RESET_PASSWORD_SUCCESS;
import static tcucl.back_tcucl.controller.ControllerConstante.*;

@RestController
@RequestMapping(REST_API + REST_AUTH)
public class AuthController {

    private final AuthentificationService authentificationService;
    private final PasswordResetService passwordResetService;
    private final LimiteTentativesConnexion limiteTentatives;

    public AuthController(AuthentificationService authentificationService, PasswordResetService passwordResetService,
                          LimiteTentativesConnexion limiteTentatives) {
        this.authentificationService = authentificationService;
        this.passwordResetService = passwordResetService;
        this.limiteTentatives = limiteTentatives;
    }

    //connexion de base
    @PostMapping(REST_CONNEXION)
    public ResponseEntity<?> connexion(@RequestBody ConnexionDto connexionDto, HttpServletRequest requete) {
        String ip = requete.getRemoteAddr();
        limiteTentatives.verifier(connexionDto.getEmail(), ip);
        try {
            var reponse = authentificationService.connexion(connexionDto);
            limiteTentatives.succes(connexionDto.getEmail());
            return ResponseEntity.ok(reponse);
        } catch (MauvaisIdentifiantsException e) {
            limiteTentatives.echec(connexionDto.getEmail(), ip);
            throw e;
        }
    }

    //processus d'inscription
    @PostMapping(REST_CHANGE_MDP_PREMIERE_CONNEXION)
    public ResponseEntity<?> changePassword(@RequestBody ChangePasswordDto changePasswordDto) {
        authentificationService.changePassword(changePasswordDto);
        return ResponseEntity.ok(REST_MESSAGE_MDP_BIEN_MIS_A_JOUR_PREMIERE_CONNEXION);

    }

    @PostMapping(REST_FORGOT_PASSWORD)
    public ResponseEntity<String> requestPasswordReset(@RequestBody PasswordResetRequestDto requestDto, HttpServletRequest httpServletRequest) {
        String requestIp = httpServletRequest.getRemoteAddr();
        String userAgent = httpServletRequest.getHeader("User-Agent");
        passwordResetService.requestReset(requestDto, requestIp, userAgent);
        return ResponseEntity.ok(MESSAGE_RESET_PASSWORD_REQUEST);
    }

    @PostMapping(REST_RESET_PASSWORD)
    public ResponseEntity<String> confirmPasswordReset(@RequestBody PasswordResetConfirmDto confirmDto) {
        passwordResetService.confirmReset(confirmDto);
        return ResponseEntity.ok(MESSAGE_RESET_PASSWORD_SUCCESS);
    }


}

