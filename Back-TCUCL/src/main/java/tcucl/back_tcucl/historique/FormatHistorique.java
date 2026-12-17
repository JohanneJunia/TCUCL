package tcucl.back_tcucl.historique;

import java.util.*;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;

/** Reconnaissance déterministe : un en-tête unique et des alias explicites, jamais de rapprochement flou. */
final class FormatHistorique {
    private FormatHistorique() {}
    static String normal(Object v) {
        return LecteurBilan.cle(Objects.toString(v,"")) .replace("Œ","OE").replace("²","2").replace("³","3").replaceAll("[^A-Z0-9]","");
    }
    static String nombre(Object v) {
        if(v instanceof java.math.BigDecimal n){
            var f=java.text.NumberFormat.getNumberInstance(Locale.FRANCE);
            f.setMaximumFractionDigits(Math.max(0,n.scale()));
            return f.format(n);
        }
        return Objects.toString(v,"—");
    }
    static boolean texte(Object v,String s) {return v instanceof String && normal(v).equals(normal(s));}
    // Recherche d'une structure décalée verticalement, sans choisir arbitrairement une occurrence.
    static OptionalInt decalage(Map<String,Object> v,Map<String,String> entetes) {
        var offsets=new ArrayList<Integer>();
        if(entetes.isEmpty())return OptionalInt.empty();
        // Chercher parmi les cellules présentes plutôt que supposer un déplacement maximal du tableau.
        var ancre=entetes.entrySet().stream().sorted(Map.Entry.comparingByKey()).findFirst().orElseThrow();
        char colonne=ancre.getKey().charAt(0);
        int ligne=Integer.parseInt(ancre.getKey().substring(1));
        for(var cellule:v.entrySet()){
            String adresse=cellule.getKey();
            if(!adresse.matches(colonne+"[1-9][0-9]{0,6}")||!texte(cellule.getValue(),ancre.getValue()))continue;
            int d=Integer.parseInt(adresse.substring(1))-ligne;
            boolean ok=true;
            for(var e:entetes.entrySet()){
                String a=e.getKey();int k=Integer.parseInt(a.substring(1))+d;
                if(k<1||!texte(v.get(a.substring(0,1)+k),e.getValue())){ok=false;break;}
            }
            if(ok)offsets.add(d);
        }
        return offsets.size()==1?OptionalInt.of(offsets.get(0)):OptionalInt.empty();
    }
    static final Map<String,String> NUMERIQUE=Map.of("B8","Nombre","C8","Durée d'amortissement",
        "D8","Emissions de GES précises connues?","E8","Emissions réelles par produit (kgCO2e)");
    static final Map<String,String> PARKINGS=Map.of("B6","Nom /adresse","C6","Date construction",
        "D6","Emissions GES connues ?","E6","Emissions de GES réelles (TCO2e/an)",
        "F6","Type","G6","Nombre de m²","H6","Type de structure");
    static final Map<String,String> MOBILITE=Map.of("C6","PROS","E6","STAGES ETUDIANTS","G6","SEMESTRES ETUDIANTS",
        "C7","Avion","D7","Train","E7","Avion","F7","Train","G7","Avion","H7","Train");
    static EnumMobInternationale_Pays pays(Object v){
        if(!(v instanceof String))return null;
        String n=normal(v);
        // Variantes attestées. Les régions (Écosse, etc.) ne sont pas fusionnées avec un pays.
        n=switch(n){case "ETHIOPHIE" -> "ETHIOPIE";case "GUATELAMA" -> "GUATEMALA";default -> n;};
        final String cle=n;
        var candidats=Arrays.stream(EnumMobInternationale_Pays.values())
            .filter(e->normal(e.getLibelle()).equals(cle)).toList();
        if(candidats.isEmpty())   // « Fidji » pour « Fidji (iles) », « Maurice » pour « Maurice (ile) »
            candidats=Arrays.stream(EnumMobInternationale_Pays.values())
                .filter(e->normal(e.getLibelle().replaceAll("\\(.*?\\)","")).equals(cle)).toList();
        return candidats.size()==1?candidats.get(0):null;
    }
    /**
     * Pays reconnu par son nom, ou à défaut par la distance de référence du classeur : la liste des destinations
     * de la plateforme reprend celle du classeur, avec parfois un autre libellé (« Congo » / « République
     * démocratique du Congo »). La distance n'est retenue que si elle désigne une seule destination.
     */
    static EnumMobInternationale_Pays pays(Object v,Object distance){
        var p=pays(v);
        if(p!=null||!(v instanceof String)||!(distance instanceof java.math.BigDecimal d)||d.signum()<=0)return p;
        var candidats=Arrays.stream(EnumMobInternationale_Pays.values())
            .filter(e->e.getDistanceMoyenneVolOiseau()!=null&&d.compareTo(java.math.BigDecimal.valueOf(e.getDistanceMoyenneVolOiseau()))==0).toList();
        return candidats.size()==1?candidats.get(0):null;
    }
}
