package tcucl.back_tcucl.exceptionPersonnalisee;

/** Diagnostic métier utilisable par l'API, sans exception SQL ni détail serveur. */
public class FacteurManquantException extends IllegalStateException {
    public FacteurManquantException(String message) { super(message); }
}
