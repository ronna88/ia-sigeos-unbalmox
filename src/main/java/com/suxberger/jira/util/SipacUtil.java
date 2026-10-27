package com.suxberger.jira.util;

/** Regra única para decidir se a RA informou um número SIPAC de verdade. */
public final class SipacUtil {

    private SipacUtil() {
    }

    /** Sem SIPAC: vazio ou escrito "NAO"/"NÃO" (qualquer texto que contenha nao, NAO, não ou NÃO). */
    public static boolean semSipac(String sipac) {
        return sipac == null || sipac.isBlank()
                || sipac.contains("NAO") || sipac.contains("nao")
                || sipac.contains("NÃO") || sipac.contains("não");
    }
}
