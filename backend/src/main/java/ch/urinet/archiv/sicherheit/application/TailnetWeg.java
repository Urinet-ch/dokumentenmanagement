package ch.urinet.archiv.sicherheit.application;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class TailnetWeg {

    private final QuellAdresse proxies;

    public TailnetWeg(QuellAdresse proxies) {
        this.proxies = proxies;
    }

    public boolean istTailnet(String peer, List<String> merkmale) {
        return proxies.vertrauenswuerdig(peer) && merkmale != null && merkmale.equals(List.of("tailnet"));
    }

    public boolean istVertrauenswuerdig(String peer) {
        return proxies.vertrauenswuerdig(peer);
    }
}
