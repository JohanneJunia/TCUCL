package tcucl.back_tcucl.service.impl;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tcucl.back_tcucl.dto.ChangePasswordDto;
import tcucl.back_tcucl.dto.InscriptionDto_SuperAdmin;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.manager.UtilisateurManager;
import tcucl.back_tcucl.service.EntiteService;
import tcucl.back_tcucl.service.PermissionService;

@Service("permissionService")
public class PermissionServiceImpl implements PermissionService {

    private final UtilisateurManager utilisateurManager;
    private final EntiteService entiteService;

    public PermissionServiceImpl(UtilisateurManager utilisateurManager, EntiteService entiteService) {
        this.utilisateurManager = utilisateurManager;
        this.entiteService = entiteService;
    }

    @Override
    public boolean utilisateurPeutChangerMdp(Authentication authentication, ChangePasswordDto changePasswordDto) {
        return authentication.getName().equals(changePasswordDto.getEmail());
    }

    @Override
    public boolean adminPeutModifierUtilisateur(Authentication authentication, Long utilisateurId) {
        return estAdminDe(authentication.getName(), utilisateurId);
    }

    private boolean estAdminDe(String adminEmail, String utilisateurEmail) {
        Entite entiteAdmin = utilisateurManager.getUtilisateurParEmail(adminEmail).getEntite();
        Entite entiteUtilisateur = utilisateurManager.getUtilisateurParEmail(utilisateurEmail).getEntite();
        return memeEntite(entiteAdmin, entiteUtilisateur);
    }

    private boolean estAdminDe(String adminEmail, Long utilisateurId) {
        Entite entiteAdmin = utilisateurManager.getUtilisateurParEmail(adminEmail).getEntite();
        Entite entiteUtilisateur = utilisateurManager.getUtilisateurParId(utilisateurId).getEntite();
        return memeEntite(entiteAdmin, entiteUtilisateur);
    }

    private boolean estAdminDeEntite(String adminEmail, Long entiteId){
        Entite entiteAdmin = utilisateurManager.getUtilisateurParEmail(adminEmail).getEntite();
        Entite entiteCible = entiteService.getEntiteById(entiteId);
        return memeEntite(entiteAdmin, entiteCible);
    }

    private boolean memeEntite(Entite admin, Entite cible) {
        return admin != null && cible != null && admin.getId() != null
                && admin.getId().equals(cible.getId());
    }
}
