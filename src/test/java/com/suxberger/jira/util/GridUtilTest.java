package com.suxberger.jira.util;

import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection.ColumnsProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection.ColumnsProjection.DescProjection;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class GridUtilTest {

    private static RowsProjection linha(String productid, String idVtiger, String qtde, String retirada) {
        return new RowsProjection(new ColumnsProjection(new DescProjection("L" + productid, productid), qtde,
                retirada, "99", "UN", idVtiger));
    }

    private static GridDataProjection grid(RowsProjection... linhas) {
        return new GridDataProjection(List.of(linhas));
    }

    private static String qtde(GridDataProjection g, int i) {
        return g.rows().get(i).columns().qtde();
    }

    @Test
    void somaRepetidosPreservandoOrdemDaPrimeiraOcorrencia() {
        var original = grid(linha("44041", null, "5", null), linha("1", null, "1", null),
                linha("44041", null, "2", null));

        var somado = GridUtil.somarRepetidos(original);

        assertEquals(2, somado.rows().size());
        assertEquals("44041", somado.rows().get(0).columns().desc().productid());
        assertEquals("7", qtde(somado, 0));
        assertNull(somado.rows().get(0).columns().qtde_retirada());
        assertEquals("1", qtde(somado, 1));
        assertEquals("99", somado.rows().get(0).columns().qtdestoque());
        assertEquals(3, original.rows().size());
        assertEquals("5", qtde(original, 0));
    }

    @Test
    void usaQtdeRetiradaQuandoQtdeVazia() {
        var somado = GridUtil.somarRepetidos(grid(linha("1", null, "", "3"), linha("1", null, null, "4")));

        assertEquals("7", qtde(somado, 0));
    }

    @Test
    void aceitaVirgulaDecimalESemZerosAEsquerda() {
        var somado = GridUtil.somarRepetidos(grid(linha("1", null, "1,5", null), linha("1", null, "1.0", null)));

        assertEquals("2.5", qtde(somado, 0));
    }

    @Test
    void chavePorIdVtigerEDepoisPorProductid() {
        var somado = GridUtil.somarRepetidos(grid(
                linha("T1", "VT-9", "1", null),   // id_vtiger manda
                linha("T2", "VT-9", "2", null),
                linha("55", "", "3", null),       // id_vtiger vazio: cai em productid
                linha("55", null, "4", null)));

        assertEquals(2, somado.rows().size());
        assertEquals("3", qtde(somado, 0));
        assertEquals("7", qtde(somado, 1));
    }

    @Test
    void gridSemRepeticaoDevolveOMesmo() {
        var original = grid(linha("1", null, "1", null), linha("2", null, "2", null));

        assertSame(original, GridUtil.somarRepetidos(original));
    }

    @Test
    void linhaInvalidaNaoEhEscondidaNemSomada() {
        var original = grid(linha("1", null, "5", null), linha("1", null, "abc", null),
                linha("1", null, null, null), linha("1", null, "2", null), linha("1", null, "0", null));

        var somado = GridUtil.somarRepetidos(original);

        assertEquals(4, somado.rows().size());
        assertEquals("7", qtde(somado, 0));
        assertEquals("abc", qtde(somado, 1));
        assertNull(qtde(somado, 2));
        assertEquals("0", qtde(somado, 3));
    }

    @Test
    void linhaSemProdutoFicaComoEstaNaMesmaPosicao() {
        var semId = linha(null, null, "1", null);
        var somado = GridUtil.somarRepetidos(grid(semId, linha("1", null, "1", null), linha("1", null, "1", null)));

        assertSame(semId, somado.rows().get(0));
        assertEquals("2", qtde(somado, 1));
    }

    @Test
    void linhaSomadaTemIdVtigerIgualAChaveDoAgrupamento() {
        var somado = GridUtil.somarRepetidos(grid(linha("123", "", "1", null), linha("999", "123", "2", null)));

        assertEquals(1, somado.rows().size());
        assertEquals("123", somado.rows().get(0).columns().id_vtiger());
        assertEquals("3", qtde(somado, 0));
    }
}
