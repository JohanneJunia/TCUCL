package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import tcucl.back_tcucl.dto.ChangePasswordDto;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.entity.Utilisateur;
import tcucl.back_tcucl.manager.UtilisateurManager;
import tcucl.back_tcucl.service.EntiteService;
import tcucl.back_tcucl.service.impl.PermissionServiceImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PermissionsCompteTest {
    private static final String ADMIN = "admin@example.invalid";
    private final UtilisateurManager utilisateurs = mock(UtilisateurManager.class);
    private final PermissionServiceImpl service = new PermissionServiceImpl(utilisateurs, mock(EntiteService.class));

    @Test
    void laModificationDeMotDePasseEstReserveeAuCompteAuthentifie() {
        var authentification = new UsernamePasswordAuthenticationToken(ADMIN, null);

        assertThat(service.utilisateurPeutChangerMdp(authentification, new ChangePasswordDto(ADMIN, null, null)))
                .isTrue();
        assertThat(service.utilisateurPeutChangerMdp(authentification,
                new ChangePasswordDto("autre@example.invalid", null, null))).isFalse();
    }

    @Test
    void leRattachementALaMemeEntiteAutoriseLaModificationDuCompte() {
        var campus = new Entite("Campus A", "Formation");
        campus.setId(1L);
        var autreCampus = new Entite("Campus B", "Formation");
        autreCampus.setId(2L);
        when(utilisateurs.getUtilisateurParEmail(ADMIN)).thenReturn(compte(campus));
        when(utilisateurs.getUtilisateurParId(10L)).thenReturn(compte(campus));
        when(utilisateurs.getUtilisateurParId(11L)).thenReturn(compte(autreCampus));
        var authentification = new UsernamePasswordAuthenticationToken(ADMIN, null);

        assertThat(service.adminPeutModifierUtilisateur(authentification, 10L)).isTrue();
        assertThat(service.adminPeutModifierUtilisateur(authentification, 11L)).isFalse();
    }

    private Utilisateur compte(Entite entite) {
        var utilisateur = new Utilisateur();
        utilisateur.setEntite(entite);
        return utilisateur;
    }
}
