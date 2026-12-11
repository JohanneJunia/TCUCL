package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import static org.junit.jupiter.api.Assertions.*;

class DetailsSyntheseHistoriqueTest {
    @Test
    void preserveZeroAbsentEtValeurHorsPostesHabituels() throws Exception {
        try (var w = new XSSFWorkbook()) {
            var a = w.createSheet("ACCUEIL");
            ligne(a,0,1,"BILAN PAR SCOPE / POSTES",null,null);
            ligne(a,1,1,"1. Emissions directes des sources fixes de combustion",0d,null);
            ligne(a,2,1,"3. Emissions directes des procédés hors énergie",null,null);
            ligne(a,3,1,"12. Transport de marchandise amont",10d,null);
            ligne(a,4,1,"Bilan carbone totale",10d,null);
            var e = w.createSheet("ENERGIE");
            ligne(e,0,0,"Surface totale bâtiments",100d,"m²");
            ligne(e,1,0,"Consommation d'énergie finale par m²",20d,"kWh/m²");
            ligne(e,2,0,"Intensité carrbone par m²",5d,"kgCO2e/m²");
            var dto = new SyntheseEGESResultatDto();
            DetailsSyntheseHistorique.lire(w,new BigDecimal("15")).appliquer(dto);
            assertEquals(0f,dto.getEmissionDirecteCombustion());
            assertNull(dto.getEmissionDirecteHorsEnergie());
            assertEquals(10f,dto.getTransportMarchandiseAmont());
            assertEquals(10f,dto.getBilanCarboneTotalScope());
            assertEquals(150f,dto.getBilanCarboneTotalParM2());
            assertEquals(20f,dto.getConsoEnergieFinaleParM2());
            assertTrue(dto.getAvertissementsCalcul().stream().anyMatch(x -> x.contains("5.00 tCO₂e")));
        }
    }
    @Test
    void neConvertitPasUneUniteInconnueNiUneErreurExcelEnZero() throws Exception {
        try (var w = new XSSFWorkbook()) {
            var a = w.createSheet("ACCUEIL");
            ligne(a,0,1,"BILAN PAR SCOPE / POSTES",null,null);
            ligne(a,1,1,"11. Déchets",null,null);
            a.getRow(1).createCell(2).setCellErrorValue(FormulaError.DIV0.getCode());
            var e = w.createSheet("ENERGIE");
            ligne(e,0,0,"Surface totale bâtiments",10d,"ha");
            var dto = new SyntheseEGESResultatDto();
            DetailsSyntheseHistorique.lire(w,BigDecimal.ONE).appliquer(dto);
            assertNull(dto.getDechet());
            assertNull(dto.getSurfaceTotaleBatiments());
            assertNull(dto.getBilanCarboneTotalParM2());
            assertFalse(dto.isCalculComplet());
        }
    }
    private static void ligne(Sheet s,int r,int c,String titre,Double valeur,String unite) {
        var row=s.createRow(r);
        row.createCell(c).setCellValue(titre);
        if(valeur!=null) row.createCell(c+1).setCellValue(valeur);
        if(unite!=null) row.createCell(c+2).setCellValue(unite);
    }
    @Test
    void proposeUniquementUnEcartCorrespondantALaMobiliteEtUneSommeCoherente() throws Exception {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var archive = ReconciliationScopesTest.archive(java.util.Map.of("Déplacements internationaux",5,"Energie",10));
        var valeurs = new java.util.HashMap<String,BigDecimal>();
        valeurs.put("bilanCarboneTotalScope",BigDecimal.TEN);
        valeurs.put("deplacementProfessionnel",BigDecimal.TEN);
        var d = new DetailsSyntheseHistorique(valeurs,java.util.List.of());
        var prop = ReconciliationScopes.proposer(archive,d);
        assertTrue(prop.isEligible());
        assertEquals(1,prop.options().size());
        assertThrows(IllegalArgumentException.class,() -> ReconciliationScopes.activer(prop,ReconciliationScopes.Poste.AUTRES_EMISSIONS_INDIRECTES,"motif","admin","date"));
        valeurs.put("bilanCarboneTotalScope",new BigDecimal("9"));
        assertFalse(ReconciliationScopes.proposer(archive,d).isEligible());
        valeurs.put("bilanCarboneTotalScope",BigDecimal.TEN);
        valeurs.put("deplacementProfessionnel",new BigDecimal("9"));
        assertFalse(ReconciliationScopes.proposer(archive,d).isEligible());
    }
}
