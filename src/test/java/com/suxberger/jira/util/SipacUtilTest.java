package com.suxberger.jira.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SipacUtilTest {

    @Test
    void textoComNaoEmQualquerCaixaOuAcentoEhSemSipac() {
        for (String s : new String[]{"NAO", "nao", "Nao", "NÃO", "não", "Não", "não possui", "NAO SE APLICA", "", " ", null}) {
            assertTrue(SipacUtil.semSipac(s), String.valueOf(s));
        }
    }

    @Test
    void numeroEEmergenciaSaoSipacValido() {
        for (String s : new String[]{"2026/123", "23106.012345/2026-11", "EMERGENCIA", "Emergência"}) {
            assertFalse(SipacUtil.semSipac(s), s);
        }
    }
}
