package tcucl.back_tcucl.dto;

import java.util.ArrayList;
import java.util.List;

public class SyntheseConsolideeDto {
    private Integer annee;
    private Integer nombreEntites;
    private Integer effectifTotalConsolide;
    private Float bilanCarboneTotalConsolide;
    private SyntheseEGESResultatDto totalParPoste = new SyntheseEGESResultatDto();
    private List<EntiteSyntheseItemDto> entites = new ArrayList<>();

    public static class EntiteSyntheseItemDto {
        private Long entiteId;
        private String entiteNom;
        private String entiteType;
        private SyntheseEGESResultatDto synthese;

        public Long getEntiteId() { return entiteId; }
        public void setEntiteId(Long entiteId) { this.entiteId = entiteId; }
        public String getEntiteNom() { return entiteNom; }
        public void setEntiteNom(String entiteNom) { this.entiteNom = entiteNom; }
        public String getEntiteType() { return entiteType; }
        public void setEntiteType(String entiteType) { this.entiteType = entiteType; }
        public SyntheseEGESResultatDto getSynthese() { return synthese; }
        public void setSynthese(SyntheseEGESResultatDto synthese) { this.synthese = synthese; }
    }

    public Integer getAnnee() { return annee; }
    public void setAnnee(Integer annee) { this.annee = annee; }
    public Integer getNombreEntites() { return nombreEntites; }
    public void setNombreEntites(Integer nombreEntites) { this.nombreEntites = nombreEntites; }
    public Integer getEffectifTotalConsolide() { return effectifTotalConsolide; }
    public void setEffectifTotalConsolide(Integer effectifTotalConsolide) { this.effectifTotalConsolide = effectifTotalConsolide; }
    public Float getBilanCarboneTotalConsolide() { return bilanCarboneTotalConsolide; }
    public void setBilanCarboneTotalConsolide(Float bilanCarboneTotalConsolide) { this.bilanCarboneTotalConsolide = bilanCarboneTotalConsolide; }
    public SyntheseEGESResultatDto getTotalParPoste() { return totalParPoste; }
    public void setTotalParPoste(SyntheseEGESResultatDto totalParPoste) { this.totalParPoste = totalParPoste; }
    public List<EntiteSyntheseItemDto> getEntites() { return entites; }
    public void setEntites(List<EntiteSyntheseItemDto> entites) { this.entites = entites; }
}
