package tcucl.back_tcucl.entity.onglet.numerique;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import tcucl.back_tcucl.dto.onglet.numerique.EquipementNumeriqueDto;
import tcucl.back_tcucl.entity.onglet.Onglet;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "numerique_onglet")
public class NumeriqueOnglet extends Onglet {


    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "equipement_numerique_id")
    @Valid
    List<EquipementNumerique> equipementNumeriqueList = new ArrayList<>();

    private Boolean useMethodSimplifiee = false;
    private Float TraficCloudUtilisateur = 0f;
    private Float TraficTipUtilisateur = 0f;
    private Float PartTraficFranceEtranger = 0.55f; // Valeur par défaut, peut être modifiée

    public NumeriqueOnglet() {
        super();
    }

    @AssertTrue(message = "La part de Trafic en France doit être comprise entre 0 et 1.")
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isPartTraficFranceEtrangerValid() {
        return PartTraficFranceEtranger == null || (Float.isFinite(PartTraficFranceEtranger) && PartTraficFranceEtranger >= 0 && PartTraficFranceEtranger <= 1);
    }


    @AssertTrue(message = "La méthode simplifiée ne doit pas contenir de trafic cloud ou TIP positif.")
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isUseMethodSimplifieeValid() {
        return !Boolean.TRUE.equals(useMethodSimplifiee)
                || ((TraficCloudUtilisateur == null || TraficCloudUtilisateur == 0f)
                    && (TraficTipUtilisateur == null || TraficTipUtilisateur == 0f));
    }

    public Boolean getUseMethodSimplifiee() {
        return useMethodSimplifiee;
    }

    public void setUseMethodSimplifiee(Boolean useMethodSimplifiee) {
        this.useMethodSimplifiee = useMethodSimplifiee;
    }

    public Float getTraficCloudUtilisateur() {
        return TraficCloudUtilisateur;
    }

    public void setTraficCloudUtilisateur(Float traficCloudUtilisateur) {
        TraficCloudUtilisateur = traficCloudUtilisateur;
    }

    public Float getTraficTipUtilisateur() {
        return TraficTipUtilisateur;
    }

    public void setTraficTipUtilisateur(Float traficTipUtilisateur) {
        TraficTipUtilisateur = traficTipUtilisateur;
    }

    public Float getPartTraficFranceEtranger() {
        return PartTraficFranceEtranger;
    }

    public void setPartTraficFranceEtranger(Float partTraficFranceEtranger) {
        PartTraficFranceEtranger = partTraficFranceEtranger;
    }

    public List<EquipementNumerique> getEquipementNumeriqueList() {
        return equipementNumeriqueList;
    }

    public void setEquipementNumeriqueList(List<EquipementNumerique> equipementNumeriqueList) {
        this.equipementNumeriqueList = equipementNumeriqueList;
    }

    

    public void ajouterEquipementNumeriqueViaDto(EquipementNumeriqueDto equipementNumeriqueDto  ) {
        EquipementNumerique equipementNumerique = new EquipementNumerique();

        equipementNumerique.setEquipement(equipementNumeriqueDto.getEquipement());
        equipementNumerique.setNombre(equipementNumeriqueDto.getNombre());
        equipementNumerique.setDureeAmortissement(equipementNumeriqueDto.getDureeAmortissement());
        equipementNumerique.setEmissionsGesPrecisesConnues(equipementNumeriqueDto.getEmissionsGesPrecisesConnues());
        equipementNumerique.setEmissionsReellesParProduitKgCO2e(equipementNumeriqueDto.getEmissionsReellesParProduitKgCO2e());

        this.equipementNumeriqueList.add(equipementNumerique);
    }
}
