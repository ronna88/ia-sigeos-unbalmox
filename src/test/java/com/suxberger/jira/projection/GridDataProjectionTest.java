package com.suxberger.jira.projection;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GridDataProjectionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void deserializacao_completa() throws Exception {
        String json = """
                {
                  "rows": [
                    {
                      "columns": {
                        "desc": { "label": "Papel A4", "productid": "101" },
                        "qtde": "50",
                        "unit": "resma",
                        "id_vtiger": "201"
                      }
                    },
                    {
                      "columns": {
                        "desc": { "label": "Caneta azul", "productid": "102" },
                        "qtde": "100",
                        "unit": "unidade",
                        "id_vtiger": null
                      }
                    }
                  ]
                }
                """;

        GridDataProjection grid = objectMapper.readValue(json, GridDataProjection.class);

        assertEquals(2, grid.rows().size());

        var row1 = grid.rows().get(0).columns();
        assertEquals("Papel A4", row1.desc().label());
        assertEquals("101", row1.desc().productid());
        assertEquals("50", row1.qtde());
        assertEquals("resma", row1.unit());
        assertEquals("201", row1.id_vtiger());

        var row2 = grid.rows().get(1).columns();
        assertEquals("Caneta azul", row2.desc().label());
        assertNull(row2.id_vtiger());
    }

    @Test
    void deserializacao_semIdVtiger() throws Exception {
        String json = """
                {
                  "rows": [
                    {
                      "columns": {
                        "desc": { "label": "Toner", "productid": "300" },
                        "qtde": "5",
                        "unit": "unidade"
                      }
                    }
                  ]
                }
                """;

        GridDataProjection grid = objectMapper.readValue(json, GridDataProjection.class);

        assertEquals(1, grid.rows().size());
        assertNull(grid.rows().get(0).columns().id_vtiger());
        assertEquals("300", grid.rows().get(0).columns().desc().productid());
    }

    @Test
    void deserializacao_rowsVazio() throws Exception {
        String json = """
                { "rows": [] }
                """;

        GridDataProjection grid = objectMapper.readValue(json, GridDataProjection.class);

        assertNotNull(grid.rows());
        assertTrue(grid.rows().isEmpty());
    }

    @Test
    void deserializacao_camposDesconhecidosIgnorados() throws Exception {
        String json = """
                {
                  "totalCount": 3,
                  "rows": [
                    {
                      "id": "row-1",
                      "columns": {
                        "desc": { "label": "Item", "productid": "1", "extraField": "x" },
                        "qtde": "10",
                        "unit": "kg",
                        "id_vtiger": "50",
                        "preco": "99.90"
                      }
                    }
                  ]
                }
                """;

        GridDataProjection grid = objectMapper.readValue(json, GridDataProjection.class);

        assertEquals(1, grid.rows().size());
        assertEquals("Item", grid.rows().get(0).columns().desc().label());
    }
}
