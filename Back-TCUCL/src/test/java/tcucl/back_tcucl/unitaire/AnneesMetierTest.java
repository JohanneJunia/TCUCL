package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.config.AnneeConfig;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.exceptionPersonnalisee.AnneeUniversitaireDejaCreeException;
import tcucl.back_tcucl.exceptionPersonnalisee.EntiteDejaExistantAvecNomTypeException;
import tcucl.back_tcucl.manager.EntiteManager;
import tcucl.back_tcucl.manager.impl.AnneeManagerImpl;
import tcucl.back_tcucl.repository.AnneeRepository;
import tcucl.back_tcucl.service.ApplicationParamService;
import tcucl.back_tcucl.service.AuthentificationService;
import tcucl.back_tcucl.service.EntiteService;
import tcucl.back_tcucl.service.UtilisateurService;
import tcucl.back_tcucl.service.impl.EntiteServiceImpl;
import tcucl.back_tcucl.service.impl.ParametreServiceImpl;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnneesMetierTest {
    private final EntiteManager entites = mock(EntiteManager.class);
    private final ApplicationParamService parametres = mock(ApplicationParamService.class);
    private final EntiteServiceImpl service = new EntiteServiceImpl(entites, parametres);

    @Test
    void uneNouvelleEntiteRecoitToutesLesAnneesDe2019ALaDerniereOuverte() {
        when(parametres.getDerniereAnneeCreee()).thenReturn(2021);
        when(entites.save(any(Entite.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var entite = service.creerEntite("Campus", "Formation", false);

        assertThat(entite.getAnnees()).extracting(Annee::getAnneeValeur).containsExactly(2019, 2020, 2021);
        assertThat(entite.getAnnees()).allSatisfy(annee -> {
            assertThat(annee.getEntite()).isSameAs(entite);
            assertThat(annee.getOnglets()).hasSize(13);
        });
    }

    @Test
    void uneEntiteDeMemeNomEtMemeTypeEstRefuseeAvantCreation() {
        when(entites.existsEntiteByNomAndType("Campus", "Formation")).thenReturn(true);

        assertThatThrownBy(() -> service.creerEntite("Campus", "Formation", false))
                .isInstanceOf(EntiteDejaExistantAvecNomTypeException.class);
        verify(entites, never()).save(any(Entite.class));
        verifyNoInteractions(parametres);
    }

    @Test
    void leSuiviAnnuelRetourneLeStatutDeChaqueOngletYComprisApresReouverture() {
        var depot = mock(AnneeRepository.class);
        var annee = new Annee(2026);
        long id = 100;
        for (var onglet : annee.getOnglets()) {
            onglet.setId(id++);
            onglet.setEstTermine(true);
        }
        when(depot.findByEntiteIdAndAnneeValeur(1L, 2026)).thenReturn(Optional.of(annee));
        var manager = new AnneeManagerImpl(depot);

        assertThat(manager.getAllEstTermineParAnneParEntite(1L, 2026).values()).hasSize(13).containsOnly(true);

        var energie = annee.getEnergieOnglet();
        energie.setEstTermine(false);

        assertThat(manager.getAllEstTermineParAnneParEntite(1L, 2026)).containsEntry(energie.getId(), false);
    }

    @Test
    void leRattrapageAjouteUniquementLesAnneesManquantesEtIgnoreLeSuperadmin() {
        var depot = mock(EntiteService.class);
        var campus = new Entite("Campus", "Formation");
        var historique = new Annee(2020);
        historique.getGeneralOnglet().setNbEtudiant(80);
        campus.addAnnee(historique);
        var superadmin = new Entite("Administration", "SUPERADMIN");
        superadmin.addAnnee(new Annee(2000));
        when(depot.getAllEntites()).thenReturn(List.of(campus, superadmin));
        when(parametres.getDerniereAnneeCreee()).thenReturn(2021);
        var gestion = gestionDesAnnees(depot);

        gestion.completerAnneesManquantes();
        gestion.completerAnneesManquantes();

        assertThat(campus.getAnnees()).extracting(Annee::getAnneeValeur)
                .containsExactlyInAnyOrder(2019, 2020, 2021);
        assertThat(campus.getAnnees()).contains(historique);
        assertThat(historique.getGeneralOnglet().getNbEtudiant()).isEqualTo(80);
        assertThat(superadmin.getAnnees()).extracting(Annee::getAnneeValeur).containsExactly(2000);
        verify(depot).saveEntite(campus);
        verify(depot, never()).saveEntite(superadmin);
    }

    @Test
    void laRelanceIgnoreLEntiteDejaTraiteeEtNeDupliquePasLAnneeCreee() {
        int annee = AnneeConfig.getAnneeCourante();
        var depot = mock(EntiteService.class);
        var dejaTraitee = new Entite("Campus A", "Formation");
        dejaTraitee.addAnnee(new Annee(annee));
        var enAttente = new Entite("Campus B", "Formation");
        enAttente.addAnnee(new Annee(annee - 1));
        when(depot.getAllEntites()).thenReturn(List.of(dejaTraitee, enAttente));
        var gestion = gestionDesAnnees(depot);

        gestion.creerAnneeSuivante();
        assertThatThrownBy(gestion::creerAnneeSuivante).isInstanceOf(AnneeUniversitaireDejaCreeException.class);

        assertThat(enAttente.getAnnees()).extracting(Annee::getAnneeValeur).containsExactly(annee - 1, annee);
        verify(depot).saveEntite(enAttente);
        verify(depot, never()).saveEntite(dejaTraitee);
        verify(parametres).setDerniereAnneeCreee(annee);
    }

    private ParametreServiceImpl gestionDesAnnees(EntiteService depot) {
        return new ParametreServiceImpl(depot, mock(UtilisateurService.class),
                mock(AuthentificationService.class), parametres);
    }
}
