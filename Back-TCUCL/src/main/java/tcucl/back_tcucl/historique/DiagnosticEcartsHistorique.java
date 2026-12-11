package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;

/** Diagnostic indépendant du calcul métier : aucune écriture ni activation de source. */
final class DiagnosticEcartsHistorique {
    private static final BigDecimal TOL=new BigDecimal("0.00001");
    record Contribution(String secteur,String source,String constat,BigDecimal variation) {}
    record BilanEcart(String secteur,BigDecimal variationExpliquee,BigDecimal residuel,boolean expliqueNumeriquement) {}
    static List<Contribution> analyser(LecteurBilan.Bilan b,List<String> anomalies){
        var out=new ArrayList<Contribution>();
        if(b==null)return out;
        fugitives(b,anomalies,out);
        achats(b,anomalies,out);
        return List.copyOf(out);
    }
    private static Map<String,Object> cellules(LecteurBilan.Bilan b,String feuille){
        var m=new HashMap<String,Object>();
        b.postes().stream().filter(p->p.nom().equals(feuille)).forEach(p->p.cellules().forEach(c->m.put(c.adresse(),c.valeur())));
        return m;
    }
    private static BigDecimal n(Map<String,Object> m,String k){
        return m.get(k) instanceof BigDecimal v && Double.isFinite(v.doubleValue())?v:null;
    }
    private static boolean positif(BigDecimal v){return v!=null&&v.signum()>=0;}
    private static boolean proche(BigDecimal a,BigDecimal b){return a!=null&&b!=null&&a.subtract(b).abs().compareTo(TOL)<=0;}
    private static String fmt(BigDecimal v){return FormatHistorique.nombre(v.setScale(6,java.math.RoundingMode.HALF_UP).stripTrailingZeros());}
    // Les unités non répétées sont héritées uniquement dans un bloc contigu, identifié et à unité explicite.
    private record Facteur(String adresse,BigDecimal valeur) {}
    private static Facteur facteurFluide(Map<String,Object> f,Object fluide){
        if(!(fluide instanceof String nom)||nom.isBlank())return null;
        var ancres=f.entrySet().stream().filter(e->e.getKey().matches("A[1-9][0-9]*")&&FormatHistorique.texte(e.getValue(),"EMISSIONS FUGITIVES"))
            .map(e->Integer.parseInt(e.getKey().substring(1))).toList();
        if(ancres.size()!=1)return null;
        int debut=ancres.get(0)+1;
        if(!FormatHistorique.texte(f.get("C"+debut),"kgCO2e/kg de fuite fluide"))return null;
        var candidats=new ArrayList<Facteur>();
        for(int r=debut;r<=debut+300;r++){
            Object lib=f.get("A"+r),u=f.get("C"+r);BigDecimal v=n(f,"B"+r);
            if(!(lib instanceof String)||!positif(v))break;
            if(u!=null&&!FormatHistorique.texte(u,"kgCO2e/kg de fuite fluide"))break;
            if(FormatHistorique.texte(lib,nom))candidats.add(new Facteur("FACTEURS EMISSION!B"+r,v));
        }
        return candidats.size()==1&&candidats.get(0).valeur().signum()>0?candidats.get(0):null;
    }
    private static void fugitives(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        String secteur="Emissions fugitives";
        var f=cellules(b,"EMISSIONS FUGITIVES");var ref=cellules(b,"FACTEURS EMISSION");
        var d=FormatHistorique.decalage(f,Map.of("B6","Description machine","C6","Type de fluide",
            "D6","Facteur d'émission (kgCO2e/kg)","E6","Quantité fluides (en kg)","F6","Taux de fuite connu ?",
            "G6","Taux de fuite réel","I6","Taux de fuite théorique","J6","Fuite (en kg)","K6","Emissions GES (TCO2e)"));
        if(d.isEmpty())return;
        for(int r=7+d.getAsInt();r<=26+d.getAsInt();r++){
            if(!(f.get("B"+r) instanceof String s)||s.isBlank())continue;
            BigDecimal q=n(f,"E"+r),j=n(f,"J"+r),k=n(f,"K"+r),fe=n(f,"D"+r);
            if(!positif(q)||!positif(j))continue;
            boolean connu=FormatHistorique.texte(f.get("F"+r),"Oui"),inconnu=FormatHistorique.texte(f.get("F"+r),"Non");
            BigDecimal taux=n(f,(connu?"G":"I")+r);
            if(!connu&&!inconnu||!positif(taux)||taux.compareTo(BigDecimal.ONE)>0)continue;
            // Ne pas inférer un taux réel à partir d'un nombre sans format pourcentage.
            String adr="G"+r;
            if(connu&&b.postes().stream().filter(p->p.nom().equals("EMISSIONS FUGITIVES")).flatMap(p->p.cellules().stream()).noneMatch(c->c.adresse().equals(adr)&&c.format()!=null&&c.format().matches("0+(\\.0+)?%")))continue;
            BigDecimal attendu=q.multiply(taux);
            String source="EMISSIONS FUGITIVES!J"+r;
            BigDecimal tauxTheo=n(f,"I"+r);
            boolean cumul=connu&&positif(tauxTheo)&&tauxTheo.compareTo(BigDecimal.ONE)<=0&&proche(j,q.multiply(taux.add(tauxTheo)))&&!proche(j,attendu);
            boolean factorAbsent=fe==null||fe.signum()==0;
            if(connu&&!proche(j,attendu)){
                String message=source+" : fuite enregistrée "+fmt(j)+" kg, attendue "+fmt(attendu)+" kg selon le taux réel"+(cumul?" ; cumul avec le taux théorique confirmé numériquement.":".");
                anomalies.add(message);
                if(!factorAbsent&&positif(fe)&&proche(k,j.multiply(fe).movePointLeft(3)))
                    out.add(new Contribution(secteur,source,message,attendu.subtract(j).multiply(fe).movePointLeft(3)));
            }
            if(factorAbsent&&(f.get("D"+r)==null||f.get("D"+r) instanceof String x&&x.isBlank()||fe!=null&&fe.signum()==0)&&k!=null&&k.signum()==0){
                Facteur candidat=facteurFluide(ref,f.get("C"+r));
                if(candidat!=null&&!proche(attendu,BigDecimal.ZERO)){
                    String msg="EMISSIONS FUGITIVES!D"+r+" : facteur non exploité dans le résultat Excel ; "+candidat.adresse()+" = "+fmt(candidat.valeur())+" kgCO₂e/kg de fuite.";
                    anomalies.add(msg);
                    // Calcul à partir de la fuite corrigée ; ne jamais compter deux fois un cumul.
                    if(proche(j,attendu)||cumul)
                        out.add(new Contribution(secteur,"EMISSIONS FUGITIVES!D"+r,msg,attendu.multiply(candidat.valeur()).movePointLeft(3)));
                }
            }
        }
    }
    private static void achats(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        var a=cellules(b,"ACHATS");
        var d=FormatHistorique.decalage(a,Map.of("F4","Emissions GES (TCO2e/an)","G4","Incertitude","H4","Incertitude","A20","TOTAL - POSTE ACHATS"));
        if(d.isEmpty())return;
        int s=d.getAsInt();BigDecimal total=n(a,"D"+(20+s)),detail=BigDecimal.ZERO,incert=BigDecimal.ZERO;
        if(total==null)return;
        boolean incertLisible=true;
        for(int r=5+s;r<=19+s;r++){
            var f=n(a,"F"+r);
            if(f!=null)detail=detail.add(f);
            else if(a.containsKey("F"+r)&&!Objects.equals(a.get("F"+r),""))return;
            for(String c:List.of("G","H")){
                var x=n(a,c+r);
                if(x!=null)incert=incert.add(x);
                else if(a.containsKey(c+r)&&!Objects.equals(a.get(c+r),""))incertLisible=false;
            }
        }
        if(total.subtract(detail).abs().compareTo(new BigDecimal("0.01"))<=0)return;
        String source="ACHATS!D"+(20+s);
        String msg=source+" : total "+fmt(total)+" différent de la somme des seules émissions ("+fmt(detail)+"). Les colonnes d’incertitude ne sont pas des émissions.";
        anomalies.add(msg);
        if(incertLisible&&proche(total.subtract(detail),incert))
            out.add(new Contribution("Achats",source,msg+" L'écart correspond exactement aux colonnes d'incertitude.",detail.subtract(total)));
    }
    static List<BilanEcart> bilan(List<Contribution> contributions,List<ControleRecalculHistorique.Ecart> secteurs){
        var sommes=new LinkedHashMap<String,BigDecimal>();
        contributions.forEach(c->sommes.merge(c.secteur(),c.variation(),BigDecimal::add));
        return secteurs.stream().filter(e->sommes.containsKey(e.secteur())&&e.ecart()!=null)
            .map(e->{BigDecimal variation=sommes.get(e.secteur()),reste=BigDecimal.valueOf(e.ecart()).subtract(variation);
                return new BilanEcart(e.secteur(),variation,reste,reste.abs().compareTo(new BigDecimal("0.01"))<=0);}).toList();
    }
}
