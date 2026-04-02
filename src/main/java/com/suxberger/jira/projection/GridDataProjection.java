package com.suxberger.jira.projection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GridDataProjection(
        List<RowsProjection> rows
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RowsProjection(
            ColumnsProjection columns
    ) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ColumnsProjection(
                DescProjection desc,
                String qtde,
                String qtde_retirada,
                String qtdestoque,
                String unit,
                String id_vtiger
        ) {
                @JsonIgnoreProperties(ignoreUnknown = true)
                public record DescProjection(
                        String label,
                        String productid
                ) {
                }
        }
    }
}
