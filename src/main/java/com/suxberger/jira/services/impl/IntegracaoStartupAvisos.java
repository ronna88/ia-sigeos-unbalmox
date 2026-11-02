package com.suxberger.jira.services.impl;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

/** Avisos bem visíveis no startup sobre flags/configuração perigosas das integrações. */
@ApplicationScoped
public class IntegracaoStartupAvisos {

    private final boolean vtigerHabilitado;
    private final boolean almoxHabilitado;
    private final Optional<String> almoxUrl;
    private final Optional<String> almoxToken;

    public IntegracaoStartupAvisos(@ConfigProperty(name = "vtiger.enabled", defaultValue = "true") boolean vtigerHabilitado,
                                   @ConfigProperty(name = "almox.enabled", defaultValue = "false") boolean almoxHabilitado,
                                   @ConfigProperty(name = "almox.url") Optional<String> almoxUrl,
                                   @ConfigProperty(name = "almox.token") Optional<String> almoxToken) {
        this.vtigerHabilitado = vtigerHabilitado;
        this.almoxHabilitado = almoxHabilitado;
        this.almoxUrl = almoxUrl;
        this.almoxToken = almoxToken;
    }

    void aoIniciar(@Observes StartupEvent evento) {
        avisar();
    }

    void avisar() {
        if (!vtigerHabilitado) {
            Log.warn("!!! ATENÇÃO: vtiger.enabled=false (VTIGER_ENABLED=false). Nenhuma cotação será criada no Vtiger !!!");
        }
        if (almoxHabilitado && (vazio(almoxUrl) || vazio(almoxToken))) {
            Log.warn("!!! ATENÇÃO: almox.enabled=true mas ALMOX_URL ou ALMOX_TOKEN está vazio. "
                    + "Toda chamada ao Trakis vai falhar !!!");
        }
    }

    private boolean vazio(Optional<String> valor) {
        return valor.filter(v -> !v.isBlank()).isEmpty();
    }
}
