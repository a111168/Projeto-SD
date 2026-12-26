package server;

/** Utilizador registado. Imutável: pode ser lido por várias threads sem lock. */
public final class User {
    private final String username;
    private final String password;
    private final Institution institution;

    User(String username, String password, Institution institution) {
        this.username = username;
        this.password = password;
        this.institution = institution;
    }

    public String getUsername() {
        return username;
    }

    public Institution getInstitution() {
        return institution;
    }

    boolean matches(String password, String institutionName) {
        return this.password.equals(password) && institution.getName().equals(institutionName);
    }
}
