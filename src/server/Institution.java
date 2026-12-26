package server;

/** Instituição e o respetivo limite de tokens por janela (LI). */
public final class Institution {
    private final String name;
    private final int tokenLimit;

    Institution(String name, int tokenLimit) {
        this.name = name;
        this.tokenLimit = tokenLimit;
    }

    public String getName() {
        return name;
    }

    public int getTokenLimit() {
        return tokenLimit;
    }
}
