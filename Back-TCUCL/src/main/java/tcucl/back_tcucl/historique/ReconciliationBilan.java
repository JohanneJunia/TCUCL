package tcucl.back_tcucl.historique;

import java.util.*;
import java.util.function.*;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.service.impl.PosteDiagnostic;

/** Une décision fige les valeurs examinées. Aucun secteur n'est additionné deux fois. */
final class ReconciliationBilan {
    private record Poste(String id,String diagnostic,Function<SyntheseEGESResultatDto,Float> lire,
                         BiConsumer<SyntheseEGESResultatDto,Float> global,BiConsumer<SyntheseEGESResultatDto,Float> relatif) {}
    private static final List<Poste> POSTES=List.of(
        new Poste("FUGITIVES",PosteDiagnostic.FUGITIVES.libelle,SyntheseEGESResultatDto::getEmissionFugitivesGlobal,SyntheseEGESResultatDto::setEmissionFugitivesGlobal,SyntheseEGESResultatDto::setEmissionFugitivesParUsager),
        new Poste("ENERGIE",PosteDiagnostic.ENERGIE.libelle,SyntheseEGESResultatDto::getEnergieGlobal,SyntheseEGESResultatDto::setEnergieGlobal,SyntheseEGESResultatDto::setEnergieParUsager),
        new Poste("DOMICILE",PosteDiagnostic.DOMICILE_TRAVAIL.libelle,SyntheseEGESResultatDto::getMobiliteDomicileTravailGlobal,SyntheseEGESResultatDto::setMobiliteDomicileTravailGlobal,SyntheseEGESResultatDto::setMobiliteDomicileTravailParUsager),
        new Poste("FRANCE",PosteDiagnostic.AUTRES_DEPLACEMENTS_FRANCE.libelle,SyntheseEGESResultatDto::getAutreMobiliteFrGlobal,SyntheseEGESResultatDto::setAutreMobiliteFrGlobal,SyntheseEGESResultatDto::setAutreMobiliteFrParUsager),
        new Poste("INTERNATIONAL",PosteDiagnostic.MOBILITE_INTERNATIONALE.libelle,SyntheseEGESResultatDto::getMobiliteInternationalGlobal,SyntheseEGESResultatDto::setMobiliteInternationalGlobal,SyntheseEGESResultatDto::setMobiliteInternationalParUsager),
        new Poste("BATIMENTS",PosteDiagnostic.BATIMENTS_PARKINGS.libelle,SyntheseEGESResultatDto::getBatimentParkingGlobal,SyntheseEGESResultatDto::setBatimentParkingGlobal,SyntheseEGESResultatDto::setBatimentParkingParUsager),
        new Poste("NUMERIQUE",PosteDiagnostic.NUMERIQUE.libelle,SyntheseEGESResultatDto::getNumeriqueGlobal,SyntheseEGESResultatDto::setNumeriqueGlobal,SyntheseEGESResultatDto::setNumeriqueParUsager),
        new Poste("IMMOBILISATIONS",PosteDiagnostic.AUTRES_IMMOBILISATIONS.libelle,SyntheseEGESResultatDto::getAutreImmobilisationGlobal,SyntheseEGESResultatDto::setAutreImmobilisationGlobal,SyntheseEGESResultatDto::setAutreImmobilisationParUsager),
        new Poste("ACHATS",PosteDiagnostic.ACHATS.libelle,SyntheseEGESResultatDto::getAchatGlobal,SyntheseEGESResultatDto::setAchatGlobal,SyntheseEGESResultatDto::setAchatParUsager),
        new Poste("DECHETS",PosteDiagnostic.DECHETS.libelle,SyntheseEGESResultatDto::getDechetGlobal,SyntheseEGESResultatDto::setDechetGlobal,SyntheseEGESResultatDto::setDechetParUsager));
    record Choix(String id,String secteur,Float historique,Float recalcule,boolean eligible,String constat) {}
    record Valeur(String id,String secteur,float historique,float retenue,boolean recalcule) {}
    record Decision(List<Valeur> secteurs,int effectif,String auteur,String date,String motif) {}
    static List<Choix> proposer(SyntheseEGESResultatDto h,SyntheseEGESResultatDto r) {
        var out=new ArrayList<Choix>();
        var prefixes=new HashSet<String>();POSTES.forEach(p->prefixes.add(p.diagnostic()));
        prefixes.addAll(List.of(PosteDiagnostic.SCOPES.libelle,PosteDiagnostic.TOTAL.libelle));
        // Rattachement structuré : reformuler un message ne change plus l'éligibilité d'un secteur.
        var postesAvertis=r.getPostesAvertis();
        boolean global=!Objects.equals(h.getEffectifTotal(),r.getEffectifTotal())||postesAvertis.stream().anyMatch(a->!prefixes.contains(a));
        for(int i=0;i<POSTES.size();i++){
            var p=POSTES.get(i);Float a=p.lire.apply(h),b=p.lire.apply(r);
            boolean warnings=global||postesAvertis.contains(p.diagnostic());
            boolean ok=a!=null&&b!=null&&Float.isFinite(a)&&Float.isFinite(b)&&!warnings
                    && !(a>0.01f&&b<=0.01f);
            out.add(new Choix(p.id, LecteurBilan.SECTEURS.get(i),a,b,ok,
                ok?(Math.abs(a-b)>0.01f?"Écart restant : ne sélectionner qu’après contrôle des données et justification de la correction.":"Concordant : vérifier les activités."):"Calcul incomplet ou montant historique positif non reproduit."));
        }
        return List.copyOf(out);
    }
    static Decision valider(List<Choix> choix,Set<String> ids,Integer effectif,String auteur,String date,String motif) {
        if(ids==null||ids.isEmpty()||ids.size()>=POSTES.size()||effectif==null||effectif<0)
            throw new IllegalArgumentException("Sélectionnez au moins un secteur recalculé et un secteur historique.");
        if(choix.stream().filter(c->ids.contains(c.id())&&c.eligible()).count()!=ids.size())
            throw new IllegalArgumentException("Secteur non calculable ou inconnu.");
        var valeurs=new ArrayList<Valeur>();
        for(var c:choix) {
            boolean calc=ids.contains(c.id());Float v=calc?c.recalcule():c.historique();
            if(v==null||!Float.isFinite(v)||c.historique()==null||!Float.isFinite(c.historique()))
                throw new IllegalArgumentException("Montant indisponible.");
            valeurs.add(new Valeur(c.id(),c.secteur(),c.historique(),v,calc));
        }
        return new Decision(List.copyOf(valeurs),effectif,auteur,date,motif);
    }
    private static boolean proche(Float a, Float b) {
        return a != null && b != null && Float.isFinite(a) && Float.isFinite(b)
                && Math.abs((double)a-b)<=0.001;
    }

    private static boolean sommeScopesCoherente(SyntheseEGESResultatDto ref){
        Float[] postes={ref.getEmissionDirecteCombustion(),ref.getEmissionDirecteMoteurThermique(),
                ref.getEmissionDirecteHorsEnergie(),ref.getEmissionDirecteFugitives(),ref.getEmissionBiomasse(),
                ref.getEmissionIndirecteConsoElec(),ref.getEmissionIndirecteConsoVapeurChaleurFroid(),
                ref.getEmissionNonIncluseDansDirectOuIndirecte(),ref.getAchatProduitOuService(),
                ref.getImmobilisationBien(),ref.getDechet(),ref.getTransportMarchandiseAmont(),
                ref.getDeplacementProfessionnel(),ref.getLeasingAmont(),ref.getInvestissement(),
                ref.getTransportVisiteursClients(),ref.getTransportMarchandiseAval(),ref.getUtilisationProduitVendu(),
                ref.getFinVieProduitVendu(),ref.getFranchiseAval(),ref.getLeasingAval(),
                ref.getDeplacementDomicileTravail(),ref.getAutreEmissionIndirecte()};
        double somme=0;
        for(Float p:postes) if(p!=null){if(!Float.isFinite(p))return false;somme+=p;}
        return Math.abs(somme-ref.getBilanCarboneTotalScope())<=0.01;
    }

    /** Ajuster uniquement le poste dont la correspondance métier est directe.
     * Ne jamais inférer une ventilation à partir du seul écart des totaux. */
    static void completerProjection(Decision d, SyntheseEGESResultatDto mixte, SyntheseEGESResultatDto ref) {
        var dechets=d.secteurs().stream().filter(v->v.id().equals("DECHETS")).findFirst().orElseThrow();
        if (dechets.recalcule() && proche(dechets.historique(),ref.getDechet())
                && proche(dechets.historique(),ref.getDechetGlobal())
                && ref.getBilanCarboneTotalScope()!=null && Float.isFinite(ref.getBilanCarboneTotalScope())
                && d.secteurs().stream().filter(v->!v.id().equals("DECHETS")).allMatch(v->proche(v.historique(),v.retenue()))
                && POSTES.stream().allMatch(p->d.secteurs().stream().anyMatch(v->v.id().equals(p.id())&&proche(v.historique(),p.lire().apply(ref))))
                && Math.abs(dechets.retenue()-dechets.historique())>0.001
                && sommeScopesCoherente(ref)) {
            float total=ref.getBilanCarboneTotalScope()-ref.getDechet()+dechets.retenue();
            if(Float.isFinite(total)){
                mixte.setDechetScopeAjuste(dechets.retenue());
                mixte.setTotalScopeAjuste(total);
                mixte.ajouterLimiteBilan("Scopes indicatifs : seul le poste Déchets est remplacé par sa valeur validée ("
                        +ref.getDechet()+" → "+dechets.retenue()+" tCO₂e). Les autres postes restent historiques, même en cas de totaux sectoriels concordants.");
            }
        }
        boolean batimentsHistoriques=d.secteurs().stream().anyMatch(v->v.id().equals("BATIMENTS")&&!v.recalcule());
        boolean energieHistorique=d.secteurs().stream().anyMatch(v->v.id().equals("ENERGIE")&&!v.recalcule());
        Float surface=ref.getSurfaceTotaleBatiments();
        if(batimentsHistoriques && surface!=null && Float.isFinite(surface) && surface>0){
            mixte.setSurfaceTotaleBatiments(surface);
            float ratio=(float)((double)mixte.getBilanCarboneTotalGlobal()*1000/surface);
            if(Float.isFinite(ratio))mixte.setBilanCarboneTotalParM2(ratio);
            mixte.ajouterLimiteBilan("Surface du classeur historique (bâtiments conservés) ; ratio carbone calculé avec le total réconcilié.");
            if(energieHistorique){
                mixte.setConsoEnergieFinaleParM2(ref.getConsoEnergieFinaleParM2());
                mixte.setConsoEnergiePrimaireParM2(ref.getConsoEnergiePrimaireParM2());
                mixte.setIntensiteCarboneParM2(ref.getIntensiteCarboneParM2());
                mixte.ajouterLimiteBilan("Ratios énergétiques repris du classeur historique (énergie et bâtiments conservés).");
            }
        }
    }
    static SyntheseEGESResultatDto projeter(Decision d) {
        var dto=new SyntheseEGESResultatDto();dto.setBilanHistorique(true);dto.setEffectifTotal(d.effectif());
        double total=0;
        for(var p:POSTES){
            var v=d.secteurs().stream().filter(x->x.id().equals(p.id())).findFirst().orElseThrow();
            float montant=v.retenue();total+=montant;p.global.accept(dto,montant);
            if(d.effectif()>0)p.relatif.accept(dto,montant*1000/d.effectif());
        }
        dto.setBilanCarboneTotalGlobal((float)total);
        if(d.effectif()>0)dto.setBilanCarboneTotalParUsager((float)(total*1000/d.effectif()));
        dto.setSourceBilan("RECONCILIE");
        dto.setDateValidationReconciliation(d.date());
        dto.ajouterLimiteBilan("Valeurs par secteur figées à la validation. La ventilation par scope reste historique ou ajustée à titre indicatif, non réglementaire.");
        dto.setNoteReconciliationScopes("Mode réconcilié par secteur : "+d.motif());
        return dto;
    }
}
