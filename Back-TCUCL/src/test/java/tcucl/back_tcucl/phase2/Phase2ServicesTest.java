package tcucl.back_tcucl.phase2;

import jakarta.validation.Validator;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.dto.onglet.emissionFugitive.MachineEmissionFugitiveDto;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.entity.Trajectoire;
import tcucl.back_tcucl.entity.onglet.mobInternationale.MobInternationalOnglet;
import tcucl.back_tcucl.manager.EmissionFugitiveOngletManager;
import tcucl.back_tcucl.manager.MobInternationalOngletManager;
import tcucl.back_tcucl.repository.AnneeRepository;
import tcucl.back_tcucl.repository.EntiteRepository;
import tcucl.back_tcucl.repository.TrajectoireRepository;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.SyntheseEGESService;
import tcucl.back_tcucl.service.impl.OutilSuiviServiceImpl;
import tcucl.back_tcucl.service.impl.onglet.EmissionFugitiveOngletServiceImpl;
import tcucl.back_tcucl.service.impl.onglet.MobInternationalOngletServiceImpl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class Phase2ServicesTest {

    @Test
    void ticket12_propageUneFoisDansChaqueAnneeExistanteAPartirDeLaSaisie() {
        var manager = mock(EmissionFugitiveOngletManager.class);
        var service = new EmissionFugitiveOngletServiceImpl(manager, mock(FacteurEmissionService.class));
        var entite = new Entite();
        for (int annee = 2025; annee <= 2027; annee++) {
            var exercice = new Annee(annee);
            exercice.getEmissionFugitiveOnglet().setId((long) annee);
            entite.addAnnee(exercice);
        }
        var source = entite.getAnnees().get(1).getEmissionFugitiveOnglet();
        when(manager.getEmissionFugitiveOngletById(2026L)).thenReturn(source);
        var machine = new MachineEmissionFugitiveDto();

        service.ajouterMachine(2026L, machine);

        verify(manager).getEmissionFugitiveOngletById(2026L);
        verify(manager).ajouterMachine(2026L, machine);
        verify(manager).ajouterMachine(2027L, machine);
        verifyNoMoreInteractions(manager);
    }

    @Test
    void ticket54_objectifBatimentsUtiliseSonReglageEtConserveLesDecimales() {
        var annees = mock(AnneeRepository.class);
        var synthese = mock(SyntheseEGESService.class);
        var trajectoires = mock(TrajectoireRepository.class);
        var trajectoire = new Trajectoire();
        trajectoire.setReferenceYear(2026);
        trajectoire.setTargetYear(2027);
        trajectoire.setTargetPercentage(30f);
        trajectoire.setPosteReductions(Map.of("batiments", 60));
        when(annees.findByEntiteId(1L)).thenReturn(List.of(new Annee(2026)));
        when(trajectoires.findFirstByEntite_IdOrderByIdDesc(1L)).thenReturn(Optional.of(trajectoire));
        var bilan = mock(SyntheseEGESResultatDto.class);
        when(bilan.getEffectifTotal()).thenReturn(1);
        when(bilan.getBatimentParkingParUsager()).thenReturn(0.4f);
        when(synthese.getSyntheseEGESResultat(1L, 2026)).thenReturn(bilan);

        var suivi = new OutilSuiviServiceImpl(annees, synthese, trajectoires, mock(EntiteRepository.class)).loadForEntite(1L).getReal();

        int poste = suivi.getPostes().indexOf("Bâtiments et mobilier");
        assertTrue(poste >= 0);
        assertEquals(0.16f, suivi.getPostesObjectifParAn().get(2027).get(poste), 0.0001f);
    }

    @Test
    void ticket17_importeEtCumuleSeparémentAvionEtTrain() throws IOException {
        var manager = mock(MobInternationalOngletManager.class);
        var service = new MobInternationalOngletServiceImpl(manager, mock(FacteurEmissionService.class));
        var onglet = new MobInternationalOnglet();
        var validator = mock(Validator.class);
        when(validator.validate(onglet)).thenReturn(Set.of());
        ReflectionTestUtils.setField(service, "validator", validator);
        when(manager.getMobInternationalOngletById(12L)).thenReturn(onglet);
        var fichier = classeurMobilite();

        assertTrue(service.importVoyagesFromExcel(12L, fichier, false).contains("Pays fictif"));
        service.importVoyagesFromExcel(12L, fichier, true);

        assertEquals(1, onglet.getVoyages().size());
        var voyage = onglet.getVoyages().get(0);
        assertEquals(6, voyage.getFormationContinueAvion().intValue());
        assertEquals(14, voyage.getFormationContinueTrain().intValue());
        verify(manager, times(2)).save(onglet);
    }

    private MockMultipartFile classeurMobilite() throws IOException {
        try (var workbook = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet();
            var belgique = sheet.createRow(3);
            belgique.createCell(0).setCellValue("Belgique");
            belgique.createCell(7).setCellValue(3);
            belgique.createCell(8).setCellValue(7);
            var inconnue = sheet.createRow(4);
            inconnue.createCell(0).setCellValue("Pays fictif");
            inconnue.createCell(7).setCellValue(1);
            workbook.write(sortie);
            return new MockMultipartFile("file", "mobilite.xlsx", "application/octet-stream", sortie.toByteArray());
        }
    }
}
