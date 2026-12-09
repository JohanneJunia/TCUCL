package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import tcucl.back_tcucl.dto.PasswordResetConfirmDto;
import tcucl.back_tcucl.dto.PasswordResetRequestDto;
import tcucl.back_tcucl.entity.PasswordResetToken;
import tcucl.back_tcucl.entity.Utilisateur;
import tcucl.back_tcucl.exceptionPersonnalisee.PasswordPolicyException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordRateLimitException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordTokenExpiredException;
import tcucl.back_tcucl.exceptionPersonnalisee.ResetPasswordTokenInvalidException;
import tcucl.back_tcucl.repository.PasswordResetTokenRepository;
import tcucl.back_tcucl.repository.UtilisateurRepository;
import tcucl.back_tcucl.service.EmailService;
import tcucl.back_tcucl.service.impl.PasswordResetServiceImpl;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReinitialisationMotDePasseTest {
    private static final String ADRESSE = "compte@example.invalid";
    private static final String IP = "192.0.2.1";
    private static final String MOT_DE_PASSE = "ExempleValide7!";

    private final UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
    private final PasswordResetTokenRepository jetons = mock(PasswordResetTokenRepository.class);
    private final PasswordEncoder encodeur = mock(PasswordEncoder.class);
    private final EmailService emails = mock(EmailService.class);
    private final PasswordResetServiceImpl service = new PasswordResetServiceImpl(utilisateurs, jetons, encodeur, emails);

    @BeforeEach
    void configurerService() {
        ReflectionTestUtils.setField(service, "rateLimitPerIp", 5);
        ReflectionTestUtils.setField(service, "rateLimitPerUser", 3);
        ReflectionTestUtils.setField(service, "rateLimitWindowMinutes", 60);
        ReflectionTestUtils.setField(service, "tokenValiditySeconds", 600L);
        ReflectionTestUtils.setField(service, "resetPasswordUrl", "https://example.invalid/reset?lang=fr");
    }

    @Test
    void uneAdresseInconnueNeDeclencheNiCreationDeJetonNiMail() {
        service.requestReset(demande(), IP, "test");

        verify(jetons, never()).save(any(PasswordResetToken.class));
        verifyNoInteractions(emails);
    }

    @Test
    void laLimiteParIpEstAppliqueeAvantLaRechercheDuCompte() {
        when(jetons.countByRequestIpAndCreatedAtAfter(eq(IP), any(Instant.class))).thenReturn(5L);

        assertThatThrownBy(() -> service.requestReset(demande(), IP, "test"))
                .isInstanceOf(ResetPasswordRateLimitException.class);
        verifyNoInteractions(utilisateurs, emails);
    }

    @Test
    void laLimiteParCompteSAppliqueMemeAvecUneAutreIp() {
        var utilisateur = compte();
        when(utilisateurs.findByEmail(ADRESSE)).thenReturn(Optional.of(utilisateur));
        when(jetons.countByUtilisateurIdAndCreatedAtAfter(eq(7L), any(Instant.class))).thenReturn(3L);

        assertThatThrownBy(() -> service.requestReset(demande(), IP, "test"))
                .isInstanceOf(ResetPasswordRateLimitException.class);
        verify(jetons, never()).save(any(PasswordResetToken.class));
        verifyNoInteractions(emails);
    }

    @Test
    void enregistreUnJetonHacheEtMarqueSonUtilisationLorsDeLaConfirmation() {
        var utilisateur = compte();
        when(utilisateurs.findByEmail(ADRESSE)).thenReturn(Optional.of(utilisateur));
        var lien = ArgumentCaptor.forClass(String.class);
        var jeton = ArgumentCaptor.forClass(PasswordResetToken.class);

        service.requestReset(demande(), IP, "test");

        verify(emails).sendPasswordResetEmail(eq("Test"), eq("Compte"), eq(ADRESSE), lien.capture());
        verify(jetons).save(jeton.capture());
        assertThat(lien.getValue()).startsWith("https://example.invalid/reset?lang=fr&token=");
        String valeurBrute = lien.getValue().split("&token=", 2)[1];
        var enregistrement = jeton.getValue();
        assertThat(enregistrement.getTokenHash()).isNotBlank().isNotEqualTo(valeurBrute);
        assertThat(Duration.between(enregistrement.getCreatedAt(), enregistrement.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(10));

        when(jetons.findByTokenHashAndUsedAtIsNull(enregistrement.getTokenHash()))
                .thenReturn(Optional.of(enregistrement), Optional.empty());
        when(encodeur.encode(MOT_DE_PASSE)).thenReturn("mot-de-passe-encode");

        var confirmation = confirmation(valeurBrute, MOT_DE_PASSE);
        service.confirmReset(confirmation);

        assertThat(utilisateur.getMdp()).isEqualTo("mot-de-passe-encode");
        assertThat(utilisateur.getEstPremiereConnexion()).isFalse();
        assertThat(enregistrement.getUsedAt()).isNotNull().isEqualTo(utilisateur.getPasswordChangedAt());
        verify(utilisateurs).save(utilisateur);
        verify(jetons, times(2)).save(enregistrement);
        assertThatThrownBy(() -> service.confirmReset(confirmation))
                .isInstanceOf(ResetPasswordTokenInvalidException.class);
        verify(utilisateurs, times(1)).save(utilisateur);
    }

    @Test
    void unJetonExpireNeModifiePasLeCompte() {
        var enregistrement = new PasswordResetToken();
        enregistrement.setExpiresAt(Instant.now().minusSeconds(60));
        when(jetons.findByTokenHashAndUsedAtIsNull(anyString())).thenReturn(Optional.of(enregistrement));

        assertThatThrownBy(() -> service.confirmReset(confirmation("jeton", MOT_DE_PASSE)))
                .isInstanceOf(ResetPasswordTokenExpiredException.class);
        verifyNoInteractions(utilisateurs, encodeur);
        assertThat(enregistrement.getUsedAt()).isNull();
    }

    @Test
    void unMotDePasseFaibleEstRefuseAvantDeChercherLeJeton() {
        assertThatThrownBy(() -> service.confirmReset(confirmation("jeton", "faible")))
                .isInstanceOf(PasswordPolicyException.class);
        verifyNoInteractions(jetons, utilisateurs, encodeur);
    }

    private PasswordResetRequestDto demande() {
        var dto = new PasswordResetRequestDto();
        dto.setEmail(ADRESSE);
        return dto;
    }

    private PasswordResetConfirmDto confirmation(String jeton, String motDePasse) {
        var dto = new PasswordResetConfirmDto();
        dto.setToken(jeton);
        dto.setNewPassword(motDePasse);
        return dto;
    }

    private Utilisateur compte() {
        var utilisateur = new Utilisateur();
        utilisateur.setId(7L);
        utilisateur.setNom("Compte");
        utilisateur.setPrenom("Test");
        utilisateur.setEmail(ADRESSE);
        utilisateur.setEstPremiereConnexion(true);
        return utilisateur;
    }
}
