package tcucl.back_tcucl.exceptionPersonnalisee;

/** Message métier volontairement destiné à l'utilisateur, sans détail technique. */
public class DonneeInvalideException extends IllegalArgumentException {
    public DonneeInvalideException(String message) { super(message); }
    public DonneeInvalideException(String message, Throwable cause) { super(message, cause); }
}
