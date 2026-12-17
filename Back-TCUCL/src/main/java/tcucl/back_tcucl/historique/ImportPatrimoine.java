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

    /** Dates sources incompatibles avec le millésime, visibles même avant une nouvelle tentative d'import. */
    static List<String> anomaliesTemporelles(LecteurBilan.Bilan b) {
        var out=new ArrayList<String>();
        for(var p:b.postes())if(p.nom().equals("BATIMENTS")){
            var v=new HashMap<String,Object>();p.cellules().forEach(c->v.put(c.adresse(),c.valeur()));
            for(int r=8;r<=17;r++){
                String c=date(v.get("B"+r),9999),renov=date(v.get("C"+r),9999);
                signalerDate(out,b.annee(),"BATIMENTS!B"+r,c);
                signalerDate(out,b.annee(),"BATIMENTS!C"+r,renov);
                if(c!=null&&renov!=null&&renov.compareTo(c)<0)
                    out.add("BATIMENTS!C"+r+" : rénovation antérieure à la construction ; ligne non transférable.");
            }
            for(int r=25;r<=34;r++)signalerDate(out,b.annee(),"BATIMENTS!C"+r,date(v.get("C"+r),9999));
        }
        return List.copyOf(out);
    }
    private static void signalerDate(List<String> out,int annee,String source,String d){
        if(d!=null&&LocalDate.parse(d).getYear()>annee)
            out.add(source+" : date "+d+" postérieure au bilan "+annee+" ; ligne non transférable sans correction de la source.");
    }
    static void voyages(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        var decalage=FormatHistorique.decalage(v,FormatHistorique.MOBILITE);
        if(decalage.isEmpty()){warn(b,"MOB INTERNATIO","structure absente ou ambiguë");return;}
        int d=decalage.getAsInt();
        boolean format=true;
        boolean formation=headers(v,"I"+(6+d),"Formation continue / exec","I"+(7+d),"Avion","J"+(7+d),"Train");
        if(!formation && (eq(v.get("I"+(7+d)),"Avion")||eq(v.get("J"+(7+d)),"Train")))format=false;
        var candidats=new ArrayList<ImportListesHistoriques.Proposition>();
        String colDistance=null;
        for(char col='I';col<='M';col++)
            if(LecteurBilan.cle(java.util.Objects.toString(v.get(""+col+(6+d)),"")).startsWith("DISTANCE MOYENNE")){colDistance=""+col;break;}
        for(int r=9+d;r<=124+d;r++){
            if(!present(v,r,formation?"CDEFGHIJ":"CDEFGH"))continue;
            Object pays=v.get("B"+r); var p=FormatHistorique.pays(pays,colDistance==null?null:v.get(colDistance+r));
            var n=new int[8];boolean valide=format&&p!=null;
            for(int j=0;j<(formation?8:6);j++){
                Object x=v.get(""+(char)('C'+j)+r);
                if(x==null)continue;
                if(!entier(x)){valide=false;continue;}
                n[j]=i(x);
            }
            if(!valide){warn(b,"MOB INTERNATIO!B"+r,"pays, en-tête ou nombre de trajets invalide");continue;}
            if(Arrays.stream(n).allMatch(x->x==0))continue;
            if(!eq(pays,p.getLibelle()))b.avertissements().add("MOB INTERNATIO!B"+r+" : destination « "+pays+" » reconnue comme « "+p.getLibelle()+" » ; vérifier avant confirmation.");
            if(!Boolean.TRUE.equals(p.getIsAccessibleEnTrain())&&(n[1]>0||n[3]>0||n[5]>0||n[7]>0)){
                warn(b,"MOB INTERNATIO!B"+r,"train non pris en charge pour ce pays");continue;}
            add(candidats,"VOYAGES","MOB INTERNATIO!B"+r,p.getLibelle()+" · "+Arrays.stream(n).asLongStream().sum()+" trajets",p.getCode(),n[0],n[1],n[2],n[3],n[4],n[5],n[6],n[7]);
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
            add(out,"FUGITIVES",source,nom+" · "+fluide+" · "+FormatHistorique.nombre(q)+" kg",nom,fl.getCode(),f(q),connu,connu?f(taux)*100:null,connu?null:m.getCode());
        }
    }

    private static void batiments(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"A7","Nom /adresse","B7","Date construction","C7","Date dernière grosse rénovation","E7","ACV bâtiment réalisée ?",
            "F7","Emissions de GES réelles (TCO2e)","G7","Type de bâtiment","H7","Surface en m²","J7","Type de structure");
        // Un même nom peut désigner plusieurs bâtiments distincts dans le classeur (ex. « Bâtiment A »
        // construit en 1992 et en 2017). On les distingue par leurs propres caractéristiques, de façon
        // stable d'une année à l'autre, au lieu de bloquer l'import. Le nom reste modifiable ensuite.
        var repetitions=new HashMap<String,Integer>();
        var distincts=new HashMap<Integer,String>();
        for(int r=8;r<=17;r++)if(v.get("A"+r) instanceof String n&&!n.isBlank()&&present(v,r,"ABCEFGHJ")){
            repetitions.merge(LecteurBilan.cle(n),1,Integer::sum);
            String c=date(v.get("B"+r),b.annee());
            if(c!=null&&positive(v.get("H"+r)))
                distincts.put(r,n.strip()+" (construit en "+c.substring(0,4)+", "+((BigDecimal)v.get("H"+r)).stripTrailingZeros().toPlainString()+" m²)");
        }
        var occurrences=new HashMap<String,Integer>();
        distincts.values().forEach(d->occurrences.merge(LecteurBilan.cle(d),1,Integer::sum));
        for(int r=8;r<=17;r++){
            if(!present(v,r,"ABCEFGHJ"))continue;
            Object nom=v.get("A"+r),dc=v.get("B"+r),dr=v.get("C"+r),e=v.get("F"+r),surface=v.get("H"+r);
            var type=enumNom(EnumBatiment_TypeBatiment.values(),v.get("G"+r));
            var structure=enumNom(EnumBatiment_TypeStructure.values(),v.get("J"+r));
            Boolean acv=ouiNon(v.get("E"+r));
            // « ACV réalisée ? » laissé vide : la formule du classeur ne compte alors pas les émissions réelles.
            if(acv==null&&v.get("E"+r)==null)acv=Boolean.FALSE;
            String source="BATIMENTS!A"+r, construction=date(dc,b.annee()), renovation=dr==null?null:date(dr,b.annee());
            // Sans structure, le classeur applique le facteur « Réhabilitation » à un bâtiment réhabilité :
            // structure « NA » dans la plateforme, qui retient alors ce même facteur.
            boolean rehabSansStructure=acv!=null&&!acv&&structure==null&&v.get("J"+r)==null&&renovation!=null;
            if(!format||!nom(nom)||(construction==null&&(dc!=null||renovation==null))
                ||(dr!=null&&(renovation==null||construction!=null&&renovation.compareTo(construction)<0))||!positive(surface)||acv==null
                ||(acv&&!num(e))
                ||(!acv&&(type==null||type==EnumBatiment_TypeBatiment.NA
                    ||!rehabSansStructure&&(structure==null||structure==EnumBatiment_TypeStructure.NA)))){
                warn(b,source,"identité, date, surface ou données ACV/structure incomplètes");continue;
            }
            if(construction==null)
                b.avertissements().add(source+" : date de construction absente ; bâtiment amorti à partir de sa dernière grosse rénovation ("+renovation.substring(0,4)+").");
            if(rehabSansStructure)
                b.avertissements().add(source+" : structure non renseignée ; facteur « Réhabilitation » appliqué, comme dans le classeur.");
            if(!acv&&!zero(e)&&!eq(e,"a renseigner !!"))
                b.avertissements().add(source+" : émissions réelles ("+FormatHistorique.nombre(e)+" tCO₂e) saisies sans ACV ; le classeur ne les compte pas, elles ne sont pas reprises.");
            dateApprox(b,"BATIMENTS!B"+r,dc);dateApprox(b,"BATIMENTS!C"+r,dr);
            if(repetitions.getOrDefault(LecteurBilan.cle((String)nom),0)>1){
                String distinct=distincts.get(r);
                // Deux lignes de mêmes nom, année et surface restent indiscernables : elles gardent leur nom et restent bloquées.
                if(distinct!=null&&distinct.length()<=255&&occurrences.get(LecteurBilan.cle(distinct))==1){
                    b.avertissements().add(source+" : nom « "+nom+" » répété dans le classeur ; bâtiment identifié comme « "+distinct+" » (modifiable).");
                    nom=distinct;
                }
            }
            Integer codeType=type==null||type==EnumBatiment_TypeBatiment.NA?(acv?null:type.getCode()):type.getCode();
            Integer codeStructure=structure==null?(rehabSansStructure?EnumBatiment_TypeStructure.NA.getCode():null):structure.getCode();
            add(out,"BATIMENTS",source,nom+" · "+FormatHistorique.nombre(surface)+" m²",nom,construction,renovation,acv,acv?f(e):0f,codeType,f(surface),codeStructure);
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
            if((nom==null||nom instanceof String vide&&vide.isBlank())&&t!=null&&d!=null){
                // Le classeur compte l'entretien sans le rattacher à un nom : identité lisible et stable dérivée de la ligne.
                nom="Entretien sans nom · "+travaux.toString().strip()+" · "+d+" (BATIMENTS!A"+r+")";
                b.avertissements().add(source+" : entretien sans nom dans le classeur ; identifié comme « "+nom+" » (modifiable).");
            }
            if(!format||!nom(nom)||t==null||type==null||type==EnumBatiment_TypeBatiment.NA||d==null||!positive(surface)||!entier(duree)||i(duree)==0
               ||!Boolean.FALSE.equals(ouiNon(v.get("D"+r)))||!zero(v.get("E"+r))){
                warn(b,source,"entretien sans identité, quantités valides, ou ACV non prise en charge");continue;
            }
            dateApprox(b,"BATIMENTS!C"+r,dc);
            add(out,"ENTRETIENS",source,nom+" · "+travaux+" · "+v.get("F"+r)+" · "+d+" · "+FormatHistorique.nombre(surface)+" m² · "+FormatHistorique.nombre(duree)+" ans",nom,t.getCode(),d,type.getCode(),f(surface),i(duree));
        }
    }

    private static void mobilier(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        boolean format=headers(v,"B44","Nombre","C44","Poids du produit idéalement","D44","Durée d'amortissement",
            "E44","Emissions de GES précises connues?","F44","Emissions réelles par produit (kgCO2e)","G44","Emissions GES (TCO2e/an)");
        for(int r=45;r<=72;r++){
            Object q=v.get("B"+r),p=v.get("C"+r),d=v.get("D"+r),nom=v.get("A"+r),e=v.get("F"+r);
            if(zero(q))continue;
            var type=Arrays.stream(EnumBatiment_Mobilier.values()).filter(x->eq(nom,x.getLibelle())).findFirst().orElse(null);
            Boolean connu=ouiNon(v.get("E"+r));
            String date=date(v.get("DATE"+r),b.annee());
            if(!format||type==null||!entier(q)||i(q)==0||!entier(d)||i(d)==0||
                (connu==null&&v.get("E"+r)!=null)|| (p!=null&&!num(p))||(Boolean.TRUE.equals(connu)?!num(e):!zero(e))){
                warn(b,"BATIMENTS!B"+r,"mobilier : quantité, unité ou émissions non transférables");continue;
            }
            Object annuel=v.get("G"+r);
            boolean compte=annuel instanceof BigDecimal g&&g.signum()>0&&(Boolean.TRUE.equals(connu)||facteurMobilierVerifie(v,r));
            if(date==null&&v.get("DATE"+r)==null&&compte&&b.annee()>=1800){
                // Le modèle normalisé n'a pas de colonne « date d'achat » : un bien dont le classeur compte
                // l'amortissement dans le bilan est, par construction, en cours d'amortissement cette année-là.
                date=b.annee()+"-01-01";
                b.avertissements().add("BATIMENTS!B"+r+" : date d'achat absente du modèle ; date conventionnelle "+date
                    +" (bien amorti dans le résultat du classeur, à corriger si connue).");
            }
            if(date==null){warn(b,"BATIMENTS!B"+r,"date d'achat absente ou invalide ; fournir une date vérifiée");continue;}
            if(LocalDate.parse(date).getYear()<=b.annee()-i(d)){warn(b,"BATIMENTS!B"+r,"date incompatible avec un bien en cours d'amortissement");continue;}
            if(!Boolean.TRUE.equals(connu)&&!facteurMobilierVerifie(v,r)){warn(b,"BATIMENTS!B"+r,"facteur ou résultat annuel non vérifiable");continue;}
            var m=new tcucl.back_tcucl.entity.onglet.batiment.MobilierElectromenager();
            m.setMobilier(type);m.setPoidsDuProduit(p==null?null:f(p));
            if(!m.isPoidsProduitValide()){warn(b,"BATIMENTS!B"+r,"poids incompatible avec le type");continue;}
            add(out,"MOBILIER","BATIMENTS!B"+r,nom+" · "+FormatHistorique.nombre(q)+" · "+date+" · "+FormatHistorique.nombre(d)+" ans",
                type.getCode(),i(q),p==null?null:f(p),i(d),date,Boolean.TRUE.equals(connu)?f(e):null);
        }
    }
    static boolean facteurMobilierVerifie(Map<String,Object> v,int r){
        Object q=v.get("B"+r),p=v.get("C"+r),d=v.get("D"+r),g=v.get("G"+r);
        if(!positive(q)||!positive(d)||!num(g))return false;
        Object facteur=v.get((positive(p)?"N":"L")+r);
        if(!num(facteur)||!(positive(p)?FormatHistorique.texte(v.get("N44"),"FE (kgCO2e/kg produit)"):
            FormatHistorique.texte(v.get("L44"),"Facteur d'émissions (kgCO2e/produit)")))return false;
        var calcul=((BigDecimal)q).multiply((BigDecimal)facteur).multiply(positive(p)?(BigDecimal)p:BigDecimal.ONE)
            .divide(((BigDecimal)d).movePointRight(3),java.math.MathContext.DECIMAL128);
        return calcul.subtract((BigDecimal)g).abs().compareTo(new BigDecimal("0.00001"))<=0;
    }

    private static void parkings(Map<String,Object> v,LecteurBilan.Bilan b,List<ImportListesHistoriques.Proposition> out){
        var offset=FormatHistorique.decalage(v,FormatHistorique.PARKINGS);
        if(offset.isEmpty()){warn(b,"PARKINGS","structure absente ou ambiguë");return;}
        int shift=offset.getAsInt();
        boolean format=true;
        for(int r=7+shift;r<=21+shift;r++){
            if(!present(v,r,"BCDEFGH"))continue;
            Object nom=v.get("B"+r),dc=v.get("C"+r),e=v.get("E"+r),surface=v.get("G"+r);
            Boolean connu=ouiNon(v.get("D"+r));String d=date(dc,b.annee()),source="PARKINGS!B"+r;
            var type=enumNom(EnumParkingVoirie_Type.values(),v.get("F"+r));var structure=enumNom(EnumParkingVoirie_TypeStructure.values(),v.get("H"+r));
            if(!format||!nom(nom)||d==null||connu==null||(connu?surface!=null&&!positive(surface):!positive(surface))
                ||(connu&&(!num(e)||v.get("F"+r)!=null&&type!=EnumParkingVoirie_Type.NA||v.get("H"+r)!=null&&structure!=EnumParkingVoirie_TypeStructure.NA))
                ||(!connu&&(!zero(e)||type==null||type==EnumParkingVoirie_Type.NA||structure==null||structure==EnumParkingVoirie_TypeStructure.NA))){
                warn(b,source,"parking/voirie : date, surface, type ou émissions incompatibles");continue;
            }
            dateApprox(b,"PARKINGS!C"+r,dc);
            add(out,"PARKINGS",source,nom+" · "+(surface==null?"surface inconnue":FormatHistorique.nombre(surface)+" m²"),nom,d,connu,connu?f(e):0f,connu?null:type.getCode(),surface==null?null:f(surface),connu?null:structure.getCode());
        }
    }
}
