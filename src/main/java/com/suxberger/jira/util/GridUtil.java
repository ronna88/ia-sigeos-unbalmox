package com.suxberger.jira.util;

import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection.ColumnsProjection;
import io.quarkus.logging.Log;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Operações puras sobre o grid de materiais da RA (nunca mutam o grid recebido). */
public final class GridUtil {

    private GridUtil() {
    }

    public static GridDataProjection somarRepetidos(GridDataProjection grid) {
        return somarRepetidos(grid, null);
    }

    /**
     * Devolve um NOVO grid com uma linha por produto, na ordem da primeira ocorrência, com a quantidade somada
     * (qtde = soma, qtde_retirada = null, demais campos da primeira ocorrência).
     *
     * <p>Linhas sem ID de produto, ou com quantidade ausente, inválida ou <= 0, NÃO entram na soma: ficam
     * como estão, na mesma posição, para que a validação de cada sistema continue acusando o problema
     * (Trakis: PAYLOAD_INVALIDO; Vtiger: usa 0 / ignora repetida) em vez de ser escondido.
     */
    public static GridDataProjection somarRepetidos(GridDataProjection grid, String raChave) {
        if (grid == null || grid.rows() == null) {
            return grid;
        }
        List<Object> saida = new ArrayList<>();           // RowsProjection ou Grupo
        Map<String, Grupo> grupos = new LinkedHashMap<>();
        for (RowsProjection row : grid.rows()) {
            String produtoId = row.columns() == null ? null : produtoId(row.columns());
            Optional<BigDecimal> quantidade = produtoId == null ? Optional.empty() : quantidadeEfetiva(row.columns());
            if (quantidade.isEmpty()) {
                saida.add(row);
                continue;
            }
            Grupo grupo = grupos.get(produtoId);
            if (grupo == null) {
                grupo = new Grupo(produtoId, row);
                grupos.put(produtoId, grupo);
                saida.add(grupo);
            }
            grupo.parcelas.add(quantidade.get());
        }
        if (grupos.values().stream().noneMatch(g -> g.parcelas.size() > 1)) {
            return grid;
        }
        List<RowsProjection> linhas = saida.stream()
                .map(o -> o instanceof Grupo g ? g.comoLinha(raChave) : (RowsProjection) o)
                .toList();
        return new GridDataProjection(linhas);
    }

    /** id_vtiger; cai em desc.productid se nulo ou vazio. Null se nenhum dos dois existir. */
    public static String produtoId(ColumnsProjection colunas) {
        String id = colunas.id_vtiger();
        if (id == null || id.isBlank()) {
            id = colunas.desc() != null ? colunas.desc().productid() : null;
        }
        return id == null || id.isBlank() ? null : id.trim();
    }

    /** qtde se preenchida, senão qtde_retirada (vírgula decimal aceita). Vazio se ausente, inválida ou <= 0. */
    public static Optional<BigDecimal> quantidadeEfetiva(ColumnsProjection colunas) {
        String bruta = colunas.qtde() == null || colunas.qtde().isBlank() ? colunas.qtde_retirada() : colunas.qtde();
        if (bruta == null || bruta.isBlank()) {
            return Optional.empty();
        }
        try {
            BigDecimal quantidade = new BigDecimal(bruta.trim().replace(',', '.'));
            return quantidade.signum() > 0 ? Optional.of(quantidade) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static final class Grupo {
        private final String produtoId;
        private final RowsProjection primeira;
        private final List<BigDecimal> parcelas = new ArrayList<>();

        private Grupo(String produtoId, RowsProjection primeira) {
            this.produtoId = produtoId;
            this.primeira = primeira;
        }

        private RowsProjection comoLinha(String raChave) {
            if (parcelas.size() == 1) {
                return primeira;
            }
            BigDecimal soma = parcelas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            String somaTexto = soma.stripTrailingZeros().toPlainString();
            Log.info((raChave == null ? "" : raChave + ": ") + "produto " + produtoId + " em " + parcelas.size()
                    + " linhas, somado " + String.join(" + ",
                    parcelas.stream().map(p -> p.stripTrailingZeros().toPlainString()).toList()) + " = " + somaTexto);
            ColumnsProjection c = primeira.columns();
            // id_vtiger = a chave do agrupamento, para o VtigerClient nunca receber vazio quando o ID veio de productid.
            return new RowsProjection(new ColumnsProjection(c.desc(), somaTexto, null, c.qtdestoque(), c.unit(),
                    produtoId));
        }
    }
}
