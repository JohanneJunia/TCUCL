package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;

final class ControleRecalculHistorique {
    record Ecart(String secteur,Float historique,Float recalcule,Double ecart,String constat) {}
    record Rapport(List<Ecart> secteurs,List<String> anomaliesExcel,List<String> donneesNonTransferees,
                   List<String> blocages,boolean activationPossible,List<DiagnosticEcartsHistorique.Contribution> contributions,
                   List<DiagnosticEcartsHistorique.BilanEcart> ecartsExpliques) {}
    private static final List<Function<SyntheseEGESResultatDto,Float>> CHAMPS=List.of(
        SyntheseEGESResultatDto::getEmissionFugitivesGlobal,SyntheseEGESResultatDto::getEnergieGlobal,
        SyntheseEGESResultatDto::getMobiliteDomicileTravailGlobal,SyntheseEGESResultatDto::getAutreMobiliteFrGlobal,
        SyntheseEGESResultatDto::getMobiliteInternationalGlobal,SyntheseEGESResultatDto::getBatimentParkingGlobal,
        SyntheseEGESResultatDto::getNumeriqueGlobal,SyntheseEGESResultatDto::getAutreImmobilisationGlobal,
        SyntheseEGESResultatDto::getAchatGlobal,SyntheseEGESResultatDto::getDechetGlobal);
    private static boolean fini(Float f){return f!=null && Float.isFinite(f);}
    static Rapport comparer(SyntheseEGESResultatDto archive,SyntheseEGESResultatDto calc,LecteurBilan.Bilan bilan,List<String> lecture) {
        var lignes=new ArrayList<Ecart>();var anomalies=new ArrayList<String>();var donnees=new LinkedHashSet<String>();var blocages=new ArrayList<String>();
        for(int i=0;i<CHAMPS.size();i++) {
            Float h=CHAMPS.get(i).apply(archive),r=CHAMPS.get(i).apply(calc);
            String secteur=LecteurBilan.SECTEURS.get(i);
            Double delta=fini(h)&&fini(r)?r.doubleValue()-h.doubleValue():null;
            boolean different=delta==null || Math.abs(delta)>0.01;
            String constat=delta==null?"Résultat indisponible":different?"Écart à examiner":"Concordant (tolérance 0,01 tCO₂e)";
            if(fini(h)&&h>0.01 && fini(r)&&Math.abs(r)<=0.01) {
                constat="Émissions historiques non reproduites ; vérifier les activités et les facteurs.";
                donnees.add(secteur+" : le recalcul est nul malgré un résultat historique positif.");
            }
            if(different)blocages.add(secteur+" : écart non réconcilié entre les sources.");
            lignes.add(new Ecart(secteur,h,r,delta,constat));
        }
        if(!calc.isCalculComplet())blocages.add("Le recalcul comporte des avertissements de calcul.");
        if(!fini(calc.getBilanCarboneTotalGlobal()) || !fini(archive.getBilanCarboneTotalGlobal()) ||
            Math.abs(calc.getBilanCarboneTotalGlobal()-archive.getBilanCarboneTotalGlobal())>0.01)
            blocages.add("Le total recalculé ne correspond pas au total historique.");
        if(!Objects.equals(calc.getEffectifTotal(),archive.getEffectifTotal()))blocages.add("L'effectif recalculé diffère du classeur historique.");
        for(String m:lecture) {
            String n=m.toLowerCase(Locale.ROOT);
            if(n.contains("non transfér")||n.contains("non import")||n.contains("ligne conservée dans le classeur")||n.contains("conservé")&&n.contains("liste"))
                donnees.add(m);
        }
        if(bilan!=null){
            anomalies.addAll(ImportPatrimoine.anomaliesTemporelles(bilan));
            var d=cellules(bilan,"DECHETS");BigDecimal total=nombre(d,"B11");
            BigDecimal somme=BigDecimal.ZERO;boolean complet=true;
            for(int r=5;r<=9;r++){BigDecimal n=nombre(d,"F"+r);if(n==null)complet=false;else somme=somme.add(n);}
            if(complet&&total!=null&&somme.subtract(total).abs().compareTo(new BigDecimal("0.01"))>0)
                anomalies.add("DECHETS!B11 : total "+total.toPlainString()+" différent de la somme F5:F9 ("+somme.toPlainString()+").");
            var m=cellules(bilan,"MOB INTERNATIO");
            boolean zeros=true;
            for(int r=129;r<=132;r++)for(String col:List.of("E","F","G")){
                var n=nombre(m,col+r);if(n==null||n.signum()!=0)zeros=false;
            }
            if(zeros&&fini(archive.getMobiliteInternationalGlobal())&&archive.getMobiliteInternationalGlobal()>0.01)
                donnees.add("MOB INTERNATIO!E129:G132 : résultats détaillés nuls malgré un total historique positif ; aucun voyage ne peut être déduit de ce total.");
            if(!bilan.erreurs().isEmpty())anomalies.addAll(bilan.erreurs());
        } else blocages.add("Classeur historique indisponible pour les contrôles de reproductibilité.");
        var contributions=DiagnosticEcartsHistorique.analyser(bilan,anomalies);
        var explications=DiagnosticEcartsHistorique.bilan(contributions,lignes);
        if(!anomalies.isEmpty())blocages.add("Des incohérences sont présentes dans le classeur source.");
        return new Rapport(List.copyOf(lignes),List.copyOf(anomalies),List.copyOf(donnees),List.copyOf(blocages),blocages.isEmpty(),contributions,explications);
    }
    static boolean ecartsActifs(SyntheseEGESResultatDto original,SyntheseEGESResultatDto calc) {
        if(!Objects.equals(original.getEffectifTotal(),calc.getEffectifTotal()))return true;
        return CHAMPS.stream().anyMatch(f->{Float h=f.apply(original),r=f.apply(calc);return !fini(h)||!fini(r)||Math.abs(h-r)>0.01;});
    }
    private static Map<String,Object> cellules(LecteurBilan.Bilan b,String feuille){
        var m=new HashMap<String,Object>();b.postes().stream().filter(x->x.nom().equals(feuille)).forEach(p->p.cellules().forEach(c->m.put(c.adresse(),c.valeur())));return m;
    }
    private static BigDecimal nombre(Map<String,Object> m,String k){
        try{return m.get(k)==null?null:LecteurBilan.nombre(m.get(k));}catch(RuntimeException e){return null;}
    }
}
