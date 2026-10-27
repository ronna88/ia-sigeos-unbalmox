package com.suxberger.jira.util;

import java.text.Normalizer;
import java.util.Locale;

/** Regra única para decidir se a RA informou um número SIPAC de verdade. */
public final class SipacUtil {

    private SipacUtil() {
    }

    /**
     * Sem SIPAC: vazio ou escrito "NAO"/"NÃO" em qualquer caixa e com ou sem acento ("Nao", "não possui").
     * "EMERGENCIA" continua sendo um SIPAC válido.
     */
    public static boolean semSipac(String sipac) {
        if (sipac == null || sipac.isBlank()) {
            return true;
        }
        String semAcento = Normalizer.normalize(sipac, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toLowerCase(Locale.ROOT).contains("nao");
    }
}
