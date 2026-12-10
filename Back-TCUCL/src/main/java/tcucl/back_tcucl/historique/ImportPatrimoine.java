package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import tcucl.back_tcucl.entity.onglet.batiment.enums.*;
import tcucl.back_tcucl.entity.onglet.parkingVoirie.enums.*;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;
import tcucl.back_tcucl.entity.onglet.emissionFugitive.enums.*;

/** Les seules données lues sont les saisies métier du modèle historique identifié. */
final class ImportPatrimoine {
    private ImportPatrimoine() {}
    static List<ImportListesHistoriques.Proposition> lire(LecteurBilan.Poste p,Map<String,Object> v,LecteurBilan.Bilan b) {
        var out=new ArrayList<ImportListesHistoriques.Proposition>();
        switch(p.nom()) {
            case "MOB INTERNATIO" -> voyages(v,b,out);
            case "EMISSIONS FUGITIVES" -> fugitives(p,v,b,out);
            case "PARKINGS" -> parkings(v,b,out);
            case "BATIMENTS" -> {batiments(v,b,out);entretiens(v,b,out);mobilier(v,b,out);}
        }
        return out;
    }
    private static boolean eq(Object o,String s){return o instanceof String x&&LecteurBilan.cle(x).equals(LecteurBilan.cle(s));}
    private static boolean headers(Map<String,Object> v,String... p){for(int i=0;i<p.length;i+=2)if(!eq(v.get(p[i]),p[i+1]))return false;return true;}
    private static boolean present(Map<String,Object> v,int r,String cols){for(char c:cols.toCharArray())if(v.get(""+c+r)!=null)return true;return false;}
    private static boolean num(Object o){return o instanceof BigDecimal n&&n.signum()>=0&&Float.isFinite(n.floatValue());}
    private static boolean positive(Object o){return num(o)&&((BigDecimal)o).signum()>0;}
    private static boolean zero(Object o){return o==null||num(o)&&((BigDecimal)o).signum()==0;}
    private static boolean entier(Object o){return num(o)&&((BigDecimal)o).stripTrailingZeros().scale()<=0&&((BigDecimal)o).compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0;}
    private static int i(Object o){return ((BigDecimal)o).intValueExact();}
    private static float f(Object o){return ((BigDecimal)o).floatValue();}
    private static boolean nom(Object o){return o instanceof String s&&!s.isBlank()&&s.length()<=255;}
    private static Boolean ouiNon(Object o){return eq(o,"Oui")?Boolean.TRUE:eq(o,"Non")?Boolean.FALSE:null;}
    private static String codeNom(Enum<?> e){return e.name().replace('_',' ');}
    private static String normal(Object o){return LecteurBilan.cle(Objects.toString(o,"")).replaceAll("[^A-Z0-9]","");}
    private static <T extends Enum<T>> T enumNom(T[] values,Object v){return Arrays.stream(values).filter(e->normal(codeNom(e)).equals(normal(v))).findFirst().orElse(null);}
    private static void warn(LecteurBilan.Bilan b,String source,String msg){b.avertissements().add(source+" : "+msg+" ; ligne conservée dans le classeur.");}
    private static void add(List<ImportListesHistoriques.Proposition> out,String type,String source,String description,Object... values){
        out.add(new ImportListesHistoriques.Proposition(type,source,description,Arrays.asList(values),false));
    }
    private static String date(Object v, int annee) {
        try {
            LocalDate d;
            if(entier(v)&&i(v)>=1800&&i(v)<=annee)d=LocalDate.of(i(v),1,1);
            else if(v instanceof String s)d=LocalDate.parse(s.length()>=10?s.substring(0,10):s);
            else return null;
            return d.getYear()>=1800&&d.getYear()<=annee?d.toString():null;
        }catch(RuntimeException e){return null;}
    }
    private static void dateApprox(LecteurBilan.Bilan b,String source,Object v){
        if(v instanceof BigDecimal)b.avertissements().add(source+" : année seule ; date conventionnelle au 1er janvier (à vérifier).");
    }

    private static void voyages(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"C6","PROS","E6","STAGES ETUDIANTS","G6","SEMESTRES ETUDIANTS",
            "C7","Avion","D7","Train","E7","Avion","F7","Train","G7","Avion","H7","Train");
        var candidats=new ArrayList<ImportListesHistoriques.Proposition>();
        for(int r=9;r<=124;r++){
            if(!present(v,r,"CDEFGH"))continue;
            Object pays=v.get("B"+r); var p=Arrays.stream(EnumMobInternationale_Pays.values()).filter(e->eq(pays,e.getLibelle())).findFirst().orElse(null);
            var n=new int[6];boolean valide=format&&p!=null;
            for(int j=0;j<6;j++){
                Object x=v.get(""+(char)('C'+j)+r);
                if(x==null)continue;
                if(!entier(x)){valide=false;continue;}
                n[j]=i(x);
            }
            if(!valide){warn(b,"MOB INTERNATIO!B"+r,"pays, en-tête ou nombre de trajets invalide");continue;}
            if(Arrays.stream(n).allMatch(x->x==0))continue;
            if(!Boolean.TRUE.equals(p.getIsAccessibleEnTrain())&&(n[1]>0||n[3]>0||n[5]>0)){
                warn(b,"MOB INTERNATIO!B"+r,"train non pris en charge pour ce pays");continue;}
            add(candidats,"VOYAGES","MOB INTERNATIO!B"+r,p.getLibelle()+" · "+Arrays.stream(n).asLongStream().sum()+" trajets",p.getCode(),n[0],n[1],n[2],n[3],n[4],n[5],0,0);
        }
        for(var c:candidats) {
            if(candidats.stream().filter(x->x.valeurs().get(0).equals(c.valeurs().get(0))).count()>1)
                warn(b,c.source(),"pays en double, rapprochement nécessaire");
            else out.add(c);
        }
        b.avertissements().add("MOB INTERNATIO : les totaux saisis sans nombres de voyages ne sont pas convertis en trajets.");
    }

    private static void fugitives(LecteurBilan.Poste p,Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"B6","Description machine","C6","Type de fluide","E6","Quantité fluides (en kg)","F6","Taux de fuite connu ?","G6","Taux de fuite réel","H6","Type de machine");
        for(int r=7;r<=26;r++){
            if(!present(v,r,"BCEFGH"))continue;
            Object nom=v.get("B"+r),fluide=v.get("C"+r),q=v.get("E"+r),taux=v.get("G"+r),machine=v.get("H"+r);
            Boolean connu=ouiNon(v.get("F"+r));
            var fl=Arrays.stream(EnumEmissionFugitive_TypeFluide.values()).filter(e->eq(fluide,e.getLibelle())).findFirst().orElse(null);
            var m=Arrays.stream(EnumEmissionFugitive_TypeMachine.values()).filter(e->eq(machine,e.getLibelle())).findFirst().orElse(null);
            String source="EMISSIONS FUGITIVES!B"+r, adresse="G"+r;
            boolean pourcent=p.cellules().stream().anyMatch(c->c.adresse().equals(adresse)&&c.format()!=null&&c.format().matches("0+(\\.0+)?%"));
            if(!format||!nom(nom)||fl==null||!positive(q)||connu==null
                ||(connu&&(!pourcent||!num(taux)||f(taux)>1))
                ||(!connu&&(!zero(taux)||m==null||m==EnumEmissionFugitive_TypeMachine.NA))){
                warn(b,source,"fluide, quantité, machine ou pourcentage de fuite non reconnu");continue;
            }
            add(out,"FUGITIVES",source,nom+" · "+fluide+" · "+q+" kg",nom,fl.getCode(),f(q),connu,connu?f(taux)*100:null,connu?null:m.getCode());
        }
    }

    private static void batiments(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"A7","Nom /adresse","B7","Date construction","C7","Date dernière grosse rénovation","E7","ACV bâtiment réalisée ?",
            "F7","Emissions de GES réelles (TCO2e)","G7","Type de bâtiment","H7","Surface en m²","J7","Type de structure");
        for(int r=8;r<=17;r++){
            if(!present(v,r,"ABCEFGHJ"))continue;
            Object nom=v.get("A"+r),dc=v.get("B"+r),dr=v.get("C"+r),e=v.get("F"+r),surface=v.get("H"+r);
            var type=enumNom(EnumBatiment_TypeBatiment.values(),v.get("G"+r));
            var structure=enumNom(EnumBatiment_TypeStructure.values(),v.get("J"+r));
            Boolean acv=ouiNon(v.get("E"+r));
            String source="BATIMENTS!A"+r, construction=date(dc,b.annee()), renovation=dr==null?null:date(dr,b.annee());
            if(!format||!nom(nom)||construction==null||(dr!=null&&(renovation==null||renovation.compareTo(construction)<0))||!positive(surface)||acv==null
                ||(acv&&(!num(e)||(type!=null&&type!=EnumBatiment_TypeBatiment.NA)||(structure!=null&&structure!=EnumBatiment_TypeStructure.NA)))
                ||(!acv&&(!zero(e)&&!eq(e,"a renseigner !!")||type==null||type==EnumBatiment_TypeBatiment.NA||structure==null||structure==EnumBatiment_TypeStructure.NA))){
                warn(b,source,"identité, date, surface ou données ACV/structure incomplètes");continue;
            }
            dateApprox(b,"BATIMENTS!B"+r,dc);dateApprox(b,"BATIMENTS!C"+r,dr);
            add(out,"BATIMENTS",source,nom+" · "+surface+" m²",nom,construction,renovation,acv,acv?f(e):0f,acv?null:type.getCode(),f(surface),acv?null:structure.getCode());
        }
    }

    private static void entretiens(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"A24","Nom / adresse","B24","Type de travaux","C24","Date travaux","D24","ACV rénovation réalisée ?",
                "F24","Type de bâtiment","G24","Surface concernée","H24","Durée d'amortissement");
        for(int r=25;r<=34;r++){
            if(!present(v,r,"ABCDEFGH"))continue;
            Object nom=v.get("A"+r),travaux=v.get("B"+r),dc=v.get("C"+r),surface=v.get("G"+r),duree=v.get("H"+r);
            var t=enumNom(EnumBatiment_TypeTravaux.values(),travaux);var type=enumNom(EnumBatiment_TypeBatiment.values(),v.get("F"+r));
            String source="BATIMENTS!A"+r,d=date(dc,b.annee());
            if(!format||!nom(nom)||t==null||type==null||type==EnumBatiment_TypeBatiment.NA||d==null||!positive(surface)||!entier(duree)||i(duree)==0
               ||!Boolean.FALSE.equals(ouiNon(v.get("D"+r)))||!zero(v.get("E"+r))){
                warn(b,source,"entretien sans identité, quantités valides, ou ACV non prise en charge");continue;
            }
            dateApprox(b,"BATIMENTS!C"+r,dc);
            add(out,"ENTRETIENS",source,nom+" · "+travaux+" · "+surface+" m²",nom,t.getCode(),d,type.getCode(),f(surface),i(duree));
        }
    }

    private static void mobilier(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"B44","Nombre","C44","Poids du produit idéalement","D44","Durée d'amortissement",
            "E44","Emissions de GES précises connues?");
        for(int r=45;r<=72;r++){
            Object q=v.get("B"+r),p=v.get("C"+r),d=v.get("D"+r),nom=v.get("A"+r);
            if(zero(q)&&zero(p)&&zero(d))continue;
            var type=Arrays.stream(EnumBatiment_Mobilier.values()).filter(e->eq(nom,e.getLibelle())).findFirst().orElse(null);
            if(!format||type==null||!entier(q)||i(q)==0||!entier(d)||i(d)==0||!Boolean.FALSE.equals(ouiNon(v.get("E"+r)))||!zero(v.get("F"+r))
                ||!zero(p)||type==EnumBatiment_Mobilier.AUTRE_MOBILIER_EN_TONNES||type==EnumBatiment_Mobilier.AUTRE_MOBILIER_EN_EUROS){
                warn(b,"BATIMENTS!B"+r,"mobilier : quantité, date d'achat, poids ou émissions non transférables");continue;
            }
            // Aucun millésime d'achat dans ce modèle : les lignes déclarées en cours d'amortissement sont datées de l'exercice d'import.
            b.avertissements().add("BATIMENTS!B"+r+" : date d'achat absente ; mobilier non transféré pour ne pas prolonger artificiellement l'amortissement.");
        }
    }

    private static void parkings(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"B6","Nom /adresse","C6","Date construction","D6","Emissions GES connues ?","E6","Emissions de GES réelles (TCO2e/an)",
            "F6","Type","G6","Nombre de m²","H6","Type de structure");
        for(int r=7;r<=21;r++){
            if(!present(v,r,"BCDEFGH"))continue;
            Object nom=v.get("B"+r),dc=v.get("C"+r),e=v.get("E"+r),surface=v.get("G"+r);
            Boolean connu=ouiNon(v.get("D"+r));String d=date(dc,b.annee()),source="PARKINGS!B"+r;
            var type=enumNom(EnumParkingVoirie_Type.values(),v.get("F"+r));var structure=enumNom(EnumParkingVoirie_TypeStructure.values(),v.get("H"+r));
            if(!format||!nom(nom)||d==null||connu==null||!positive(surface)
                ||(connu&&(!num(e)||type!=null&&type!=EnumParkingVoirie_Type.NA||structure!=null&&structure!=EnumParkingVoirie_TypeStructure.NA))
                ||(!connu&&(!zero(e)||type==null||type==EnumParkingVoirie_Type.NA||structure==null||structure==EnumParkingVoirie_TypeStructure.NA))){
                warn(b,source,"parking/voirie : date, surface, type ou émissions incompatibles");continue;
            }
            dateApprox(b,"PARKINGS!C"+r,dc);
            add(out,"PARKINGS",source,nom+" · "+surface+" m²",nom,d,connu,connu?f(e):0f,connu?null:type.getCode(),f(surface),connu?null:structure.getCode());
        }
    }
}
