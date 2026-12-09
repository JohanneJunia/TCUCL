package tcucl.back_tcucl.unitaire;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException;
import tcucl.back_tcucl.manager.FacteurEmissionManager;
import tcucl.back_tcucl.service.impl.FacteurEmissionServiceImpl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.*;

class ImportFacteursTest {
    private final FacteurEmissionManager manager = mock(FacteurEmissionManager.class);
    private final FacteurEmissionServiceImpl service = new FacteurEmissionServiceImpl(manager);

    @ParameterizedTest
    @ValueSource(ints = {1899, 10000})
    void refuseUneAnneeHorsBornesAvantTouteEcriture(int annee) {
        var fichier = new MockMultipartFile("file", new byte[0]);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.importFacteurEmissionFromExcel(fichier, annee))
                .withMessageContaining("Année invalide");
        verifyNoInteractions(manager);
    }

    @Test
    void litUnDecimalFrancaisEtUneFormuleAvecReference() throws IOException {
        var fichier = classeur(feuille -> {
            ligne(feuille, 3, " Gaz ").createCell(2).setCellValue("1,25");
            ligne(feuille, 4, " Bois ").createCell(2).setCellFormula("C4*2");
        });

        service.importFacteurEmissionFromExcel(fichier, 2026);

        var capture = ArgumentCaptor.forClass(FacteurEmission.class);
        var ordre = inOrder(manager);
        ordre.verify(manager).deleteByAnneeValidite(2026);
        ordre.verify(manager, times(2)).save(capture.capture());
        assertThat(capture.getAllValues()).extracting(FacteurEmission::getFacteurEmission)
                .containsExactly(1.25f, 2.5f);
        assertThat(capture.getAllValues()).extracting(FacteurEmission::getType).containsExactly("Gaz", "Bois");
        assertThat(capture.getAllValues()).allSatisfy(facteur -> {
            assertThat(facteur.getCategorie()).isEqualTo("Énergie");
            assertThat(facteur.getUnite()).isEqualTo("kWh");
        });
    }

    @Test
    void unClasseurSansFacteurExploitableEchoueExplicitement() throws IOException {
        var fichier = classeur(feuille -> feuille.createRow(3).createCell(0).setCellValue("Énergie"));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.importFacteurEmissionFromExcel(fichier, 2026))
                .withMessageContaining("Aucun facteur");
        verify(manager, never()).save(any(FacteurEmission.class));
    }

    @Test
    void unFacteurAbsentEstSignaleParUneValeurDeRepliSansIdentifiant() {
        when(manager.findByCategorieAndTypeAndUnite(2026, "Énergie", "Gaz", "kWh"))
                .thenThrow(new NonTrouveGeneralCustomException("Facteur introuvable"));

        var resultat = service.findByCategorieAndTypeAndUnite(2026, " Énergie ", " Gaz ", " kWh ");

        assertThat(resultat.getFacteurEmission()).isZero();
        assertThat(resultat.getId()).isNull();
        assertThat(resultat.getUnite()).isEqualTo("kWh");
    }

    private Row ligne(Sheet feuille, int index, String type) {
        var ligne = feuille.createRow(index);
        ligne.createCell(0).setCellValue(" Énergie ");
        ligne.createCell(1).setCellValue(type);
        ligne.createCell(3).setCellValue(" kWh ");
        return ligne;
    }

    private MockMultipartFile classeur(Consumer<Sheet> remplir) throws IOException {
        try (var workbook = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            remplir.accept(workbook.createSheet());
            workbook.write(sortie);
            return new MockMultipartFile("file", "facteurs.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", sortie.toByteArray());
        }
    }
}
