package server;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Utilizadores e instituições registados.
 *
 * Um único lock protege os dois mapas, porque o registo tem de os alterar de forma
 * atómica. As secções críticas são curtas e nunca incluem operações de rede.
 */
public final class AccountManager {
    private final int institutionLimit;
    private final Lock lock = new ReentrantLock();
    private final Map<String, User> users = new HashMap<>();
    private final Map<String, Institution> institutions = new HashMap<>();

    public AccountManager(int institutionLimit) {
        this.institutionLimit = institutionLimit;
    }

    /**
     * Regista um utilizador, criando a instituição se ainda não existir.
     * Devolve false, sem alterar nada, se o nome já estiver ocupado.
     */
    public boolean register(String username, String password, String institutionName) {
        lock.lock();
        try {
            if (users.containsKey(username)) {
                return false;
            }
            Institution institution = institutions.get(institutionName);
            if (institution == null) {
                institution = new Institution(institutionName, institutionLimit);
                institutions.put(institutionName, institution);
            }
            users.put(username, new User(username, password, institution));
            return true;
        } finally {
            lock.unlock();
        }
    }

    /** Devolve o utilizador, ou null se alguma das credenciais estiver errada. */
    public User authenticate(String username, String password, String institutionName) {
        User user;
        lock.lock();
        try {
            user = users.get(username);
        } finally {
            lock.unlock();
        }
        // User é imutável, por isso a comparação pode ser feita fora do lock.
        return (user != null && user.matches(password, institutionName)) ? user : null;
    }
}
