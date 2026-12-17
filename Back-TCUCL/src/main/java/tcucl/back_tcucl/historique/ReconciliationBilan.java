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

    /** Poste de scope par défaut d'un secteur, quand le recalcul ne fournit pas sa ventilation. */
    private static final Map<String,String> POSTE_PAR_DEFAUT=Map.of(
        "FUGITIVES","emissionDirecteFugitives","DOMICILE","deplacementDomicileTravail","FRANCE","deplacementProfessionnel",
        "INTERNATIONAL","deplacementProfessionnel","BATIMENTS","immobilisationBien","NUMERIQUE","immobilisationBien",
        "IMMOBILISATIONS","immobilisationBien","ACHATS","achatProduitOuService","DECHETS","dechet");
    private static final List<String> POSTES_ENERGIE=List.of("emissionDirecteCombustion","emissionIndirecteConsoElec",
        "emissionIndirecteConsoVapeurChaleurFroid","emissionNonIncluseDansDirectOuIndirecte");
    private static ReconciliationScopes.Poste poste(String champ){
        return Arrays.stream(ReconciliationScopes.Poste.values()).filter(p->p.champ.equals(champ)).findFirst().orElseThrow();
    }
    private static String libelle(String champ){ return poste(champ).libelle; }
    /** Ramène des parts positives à un montant donné (proportionnellement). */
    private static Map<String,Double> repartir(Map<String,Double> parts,double montant){
        double somme=parts.values().stream().mapToDouble(Double::doubleValue).sum();
        var out=new LinkedHashMap<String,Double>();
        if(somme<=0) return out;
        parts.forEach((c,x)->out.put(c,montant*x/somme));
        return out;
    }
    /**
     * Où le classeur comptait un secteur. Énergie : au prorata de ses postes de scope énergie. Autres déplacements
     * France : le carburant de la flotte (seul contenu du poste moteur thermique), le reste en déplacements
     * professionnels. Autres secteurs : leur poste habituel.
     */
    private static Map<String,Double> partsHistoriques(String id,SyntheseEGESResultatDto ref,double montant){
        var parts=new LinkedHashMap<String,Double>();
        if("FRANCE".equals(id) && montant>0){
            Float carburant=ref.getEmissionDirecteMoteurThermique();
            double flotte=carburant==null||carburant<=0?0:Math.min(carburant,montant);
            if(flotte>0) parts.put("emissionDirecteMoteurThermique",flotte);
            if(montant-flotte>0) parts.put("deplacementProfessionnel",montant-flotte);
            return parts;
        }
        if("ENERGIE".equals(id)){
            for(String champ:POSTES_ENERGIE){ Float x=poste(champ).lire(ref); if(x!=null&&x>0) parts.put(champ,(double)x); }
            if(parts.isEmpty()) parts.put("emissionDirecteCombustion",1d);
            return parts;
        }
        return parts.isEmpty()?new LinkedHashMap<>(Map.of(POSTE_PAR_DEFAUT.getOrDefault(id,"emissionDirecteCombustion"),1d)):parts;
    }

    /**
     * Scopes d'un bilan réconcilié par secteur : on part des scopes du classeur (corrigés par une éventuelle
     * réconciliation des scopes) et, pour chaque secteur recalculé, on remplace sa valeur historique par sa valeur
     * recalculée. L'écart est réparti sur les postes de scope comme le recalcul ventile ce secteur ; à défaut, sur
     * son poste habituel. Le total des scopes suit ainsi exactement le total par secteur.
     */
    static void completerProjection(Decision d, SyntheseEGESResultatDto mixte, SyntheseEGESResultatDto ref) {
        completerProjection(d,mixte,ref,null);
    }
    static void completerProjection(Decision d, SyntheseEGESResultatDto mixte, SyntheseEGESResultatDto ref,
                                    Map<String,Map<String,Float>> ventilation) {
        var recalcules=d.secteurs().stream().filter(v->v.recalcule() && Math.abs((double)v.retenue()-v.historique())>0.0005).toList();
        if(!recalcules.isEmpty()){
            if(ref.getBilanCarboneTotalScope()==null || !Float.isFinite(ref.getBilanCarboneTotalScope()) || !sommeScopesCoherente(ref)) {
                mixte.ajouterLimiteBilan("Scopes non ajustés aux secteurs recalculés : ventilation historique incomplète ou incohérente.");
            } else {
                var vue=ref.copieScopes();
                double total=ref.getBilanCarboneTotalScope();
                var notes=new ArrayList<String>();
                boolean parDefaut=false;
                String negatif=null;
                for(var v:recalcules){
                    double h=v.historique(), r=v.retenue();
                    // Part du classeur : retirée des postes où le classeur la comptait.
                    Map<String,Double> avant=repartir(partsHistoriques(v.id(),ref,h),h);
                    // Part recalculée : ajoutée selon la ventilation actuelle du recalcul, ramenée à la valeur retenue.
                    Map<String,Double> partsRecalcul=new LinkedHashMap<>();
                    var detail=ventilation==null?null:ventilation.get(v.id());
                    if(detail!=null) detail.forEach((champ,x)->{ if(x!=null&&Float.isFinite(x)&&x>0) partsRecalcul.merge(champ,(double)x,Double::sum); });
                    if(partsRecalcul.isEmpty()){ parDefaut=true; partsRecalcul.putAll(avant.isEmpty()?Map.of(POSTE_PAR_DEFAUT.getOrDefault(v.id(),"emissionDirecteCombustion"),1d):avant); }
                    Map<String,Double> apres=repartir(partsRecalcul,r);
                    Map<String,Double> variation=new LinkedHashMap<>();
                    avant.forEach((c,x)->variation.merge(c,-x,Double::sum));
                    apres.forEach((c,x)->variation.merge(c,x,Double::sum));
                    var detailNote=new ArrayList<String>();
                    for(var e:variation.entrySet()){
                        if(Math.abs(e.getValue())<0.0005) continue;
                        var p=poste(e.getKey());
                        Float actuel=p.lire(vue);
                        double nouveau=(actuel==null?0:actuel)+e.getValue();
                        if(nouveau<-0.01 && negatif==null) negatif=v.secteur()+" → "+libelle(e.getKey());
                        p.appliquer(vue,(float)nouveau);
                        detailNote.add(libelle(e.getKey())+String.format(Locale.FRANCE," %+.2f",e.getValue()));
                    }
                    total+=r-h;
                    notes.add(v.secteur()+String.format(Locale.FRANCE," %.2f → %.2f t",h,r)+(detailNote.isEmpty()?"":" ("+String.join(", ",detailNote)+")"));
                }
                vue.setBilanCarboneTotalScope((float)total);
                // Un poste négatif signale une ventilation historique incompatible : rien n'est forcé.
                if(negatif!=null){
                    mixte.ajouterLimiteBilan("Scopes non ajustés aux secteurs recalculés : le poste « "+negatif+" » deviendrait négatif. Vérifiez la ventilation du classeur (réconciliation des scopes).");
                } else {
                    mixte.setScopesAjustes(vue);
                    mixte.ajouterLimiteBilan("Scopes ajustés aux secteurs recalculés (indicatif, non réglementaire) : "+String.join(" ; ",notes)
                        +(parDefaut?". Ventilation du recalcul indisponible pour certains secteurs : poste habituel retenu.":"."));
                }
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
