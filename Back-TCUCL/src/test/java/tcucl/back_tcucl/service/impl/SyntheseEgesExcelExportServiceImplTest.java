package tcucl.back_tcucl.service.impl;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.service.EntiteService;
import tcucl.back_tcucl.service.SyntheseEGESService;

import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyntheseEgesExcelExportServiceImplTest {

    @Mock
    private SyntheseEGESService syntheseEGESService;

    @Mock
    private EntiteService entiteService;

    @InjectMocks
    private SyntheseEgesExcelExportServiceImpl exportService;

    @Test
    void exportSyntheseExcel_generatesTwoSheetsWithExpectedValues() throws Exception {
        Entite entite = new Entite("Faculté de Droit", "EDUC_SUP");
        entite.setId(4L);

        SyntheseEGESResultatDto dto = new SyntheseEGESResultatDto();
        dto.setEmissionFugitivesGlobal(10.5f);
        dto.setEnergieGlobal(100.0f);
        dto.setMobiliteDomicileTravailGlobal(50.0f);
        dto.setAutreMobiliteFrGlobal(15.0f);
        dto.setMobiliteInternationalGlobal(40.0f);
        dto.setBatimentParkingGlobal(80.0f);
        dto.setNumeriqueGlobal(20.0f);
        dto.setAutreImmobilisationGlobal(5.0f);
        dto.setAchatGlobal(60.0f);
        dto.setDechetGlobal(12.0f);
        dto.setBilanCarboneTotalGlobal(392.5f);
        dto.setBilanCarboneTotalParUsager(785.0f);
        dto.setEmissionEvitee(3.5f);
        dto.setEffectifTotal(500);
        dto.setSurfaceTotaleBatiments(10000.0f);
        dto.setBilanCarboneTotalParM2(39.25f);
        dto.setConsoEnergieFinaleParM2(120.0f);
        dto.setConsoEnergiePrimaireParM2(180.0f);
        dto.setIntensiteCarboneParM2(10.0f);

        dto.setEmissionDirecteCombustion(70.0f);
        dto.setEmissionDirecteFugitives(10.5f);
        dto.setEmissionIndirecteConsoElec(30.0f);
        dto.setBilanCarboneTotalScope(392.5f);

        when(entiteService.getEntiteById(4L)).thenReturn(entite);
        when(syntheseEGESService.getSyntheseEGESResultat(4L, 2026)).thenReturn(dto);

        byte[] bytes = exportService.exportSyntheseExcel(4L, 2026);
        assertNotNull(bytes);
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(2, wb.getNumberOfSheets());
            Sheet syntheseSheet = wb.getSheet("Synthèse par poste");
            Sheet begesSheet = wb.getSheet("Bilan BEGES (Scopes)");
            assertNotNull(syntheseSheet);
            assertNotNull(begesSheet);

            assertEquals("Faculté de Droit (EDUC_SUP)", syntheseSheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("2025-2026", syntheseSheet.getRow(2).getCell(1).getStringCellValue());

            // Total row is at row 16 (5 metadata + 1 header + 10 sectors = row 16)
            assertEquals("Bilan carbone total", syntheseSheet.getRow(16).getCell(0).getStringCellValue());
            assertEquals(392.5, syntheseSheet.getRow(16).getCell(1).getNumericCellValue(), 0.01);

            // BEGES sheet total row: 5 metadata + 1 header + (5+1 Scope1) + (2+1 Scope2) + (16+1 Scope3) = row 32
            assertEquals("TOTAL BEGES", begesSheet.getRow(32).getCell(0).getStringCellValue());
            assertEquals(392.5, begesSheet.getRow(32).getCell(2).getNumericCellValue(), 0.01);
        }
    }

    @Test
    void exportSyntheseExcel_handlesEmptyOrNullDtoSafely() throws Exception {
        when(entiteService.getEntiteById(99L)).thenReturn(null);
        when(syntheseEGESService.getSyntheseEGESResultat(99L, 2025)).thenReturn(new SyntheseEGESResultatDto());

        byte[] bytes = exportService.exportSyntheseExcel(99L, 2025);
        assertNotNull(bytes);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet syntheseSheet = wb.getSheet("Synthèse par poste");
            assertEquals("Entité #99", syntheseSheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(0.0, syntheseSheet.getRow(16).getCell(1).getNumericCellValue(), 0.001);
            assertEquals("—", syntheseSheet.getRow(16).getCell(2).getStringCellValue());
        }
    }

    @Test
    void exportPartielContientLesAvertissementsDansLeClasseur() throws Exception {
        var dto = new SyntheseEGESResultatDto();
        dto.setBilanCarboneTotalGlobal(12f);
        dto.ajouterAvertissementCalcul("Énergie : facteur absent");
        when(entiteService.getEntiteById(4L)).thenReturn(new Entite("École", "EDUC_SUP"));
        when(syntheseEGESService.getSyntheseEGESResultat(4L, 2026)).thenReturn(dto);
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(exportService.exportSyntheseExcel(4L, 2026)))) {
            assertEquals(3, wb.getNumberOfSheets());
            assertTrue(wb.getSheet("Synthèse par poste").getRow(5).getCell(0).getStringCellValue().contains("provisoires"));
            assertTrue(wb.getSheet("Bilan BEGES (Scopes)").getRow(5).getCell(0).getStringCellValue().contains("provisoires"));
            assertEquals("Énergie : facteur absent", wb.getSheet("Avertissements").getRow(1).getCell(0).getStringCellValue());
        }
    }
    @Test
    void exportHistoriqueDistingueValeursAbsentesEtZeros() throws Exception {
        var dto = new SyntheseEGESResultatDto();
        dto.setBilanHistorique(true);
        dto.setEmissionDirecteCombustion(0f);
        dto.setTransportMarchandiseAmont(12f);
        dto.setBilanCarboneTotalScope(12f);
        dto.ajouterAvertissementCalcul("Postes non renseignés");
        when(entiteService.getEntiteById(99L)).thenReturn(null);
        when(syntheseEGESService.getSyntheseEGESResultat(99L,2025)).thenReturn(dto);
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(exportService.exportSyntheseExcel(99L,2025)))) {
            var sheet = wb.getSheet("Bilan BEGES (Scopes)");
            for (var row : sheet) {
                var label = row.getCell(1);
                if (label == null || label.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) continue;
                switch (label.getStringCellValue()) {
                    case "Émissions directes des sources fixes de combustion" -> assertEquals(0d,row.getCell(2).getNumericCellValue());
                    case "Émissions directes des procédés hors énergie" -> assertEquals("—",row.getCell(2).getStringCellValue());
                    case "Transport de marchandise amont" -> assertEquals(12d,row.getCell(2).getNumericCellValue());
                }
            }
            assertNotNull(wb.getSheet("Avertissements"));
        }
    }
    @Test
    void exportReconcilieNeConfondPasTotalActifEtScopesHistoriques() throws Exception {
        var mixte = new SyntheseEGESResultatDto();
        mixte.setBilanHistorique(true);
        mixte.setSourceBilan("RECONCILIE");
        mixte.setBilanCarboneTotalGlobal(3386.9836f);
        mixte.setDateValidationReconciliation("2026-12-10T23:21:18Z");
        mixte.ajouterLimiteBilan("Scopes historiques distincts");
        var archive = new SyntheseEGESResultatDto();
        archive.setBilanHistorique(true);
        archive.setBilanCarboneTotalScope(2669.4836f);
        archive.setDechet(24.607517f);
        archive.ajouterAvertissementCalcul("Écart historique non attribué");
        mixte.setReferenceHistorique(archive);
        when(syntheseEGESService.getSyntheseEGESResultat(99L,2025)).thenReturn(mixte);
        try(var wb = new XSSFWorkbook(new ByteArrayInputStream(exportService.exportSyntheseExcel(99L,2025)))) {
            assertNull(wb.getSheet("Bilan BEGES (Scopes)"));
            assertNull(wb.getSheet("Avertissements"));
            assertNotNull(wb.getSheet("Source et limites"));
            assertEquals(3386.9836,wb.getSheet("Synthèse par poste").getRow(17).getCell(1).getNumericCellValue(),0.001);
            var scopes=wb.getSheet("Scopes historiques");
            assertEquals(717.5,scopes.getRow(6).getCell(2).getNumericCellValue(),0.001);
            boolean trouve=false;
            for(var row:scopes) {
                var c=row.getCell(0);
                if(c!=null && c.getCellType()==org.apache.poi.ss.usermodel.CellType.STRING && "TOTAL HISTORIQUE".equals(c.getStringCellValue())){
                    assertEquals(2669.4836,row.getCell(2).getNumericCellValue(),0.001);
                    trouve=true;
                }
            }
            assertTrue(trouve);
        }
    }
    @Test
    void exportAjustePreserveLaValeurHistoriqueEtLeTotalIndicatif() throws Exception {
        var mixte=new SyntheseEGESResultatDto();
        mixte.setSourceBilan("RECONCILIE");mixte.setBilanHistorique(true);
        mixte.setBilanCarboneTotalGlobal(3386.9836f);
        mixte.setDechetScopeAjuste(27.107517f);mixte.setTotalScopeAjuste(3386.9836f);
        var ref=new SyntheseEGESResultatDto();
        ref.setBilanHistorique(true);ref.setDechet(24.607517f);ref.setBilanCarboneTotalScope(3384.4836f);
        mixte.setReferenceHistorique(ref);
        when(syntheseEGESService.getSyntheseEGESResultat(99L,2025)).thenReturn(mixte);
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(exportService.exportSyntheseExcel(99L,2025)))){
            var scopes=wb.getSheet("Scopes historiques ajustés");
            assertNotNull(scopes);
            assertEquals(24.607517,scopes.getRow(6).getCell(2).getNumericCellValue(),0.001);
            assertEquals(0,scopes.getRow(7).getCell(2).getNumericCellValue(),0.001);
            assertNull(wb.getSheet("Bilan BEGES (Scopes)"));
            assertEquals(24.607517f,ref.getDechet());
        }
    }
}
