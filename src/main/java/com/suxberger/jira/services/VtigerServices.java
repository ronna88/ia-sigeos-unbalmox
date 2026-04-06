package com.suxberger.jira.services;

import com.suxberger.jira.projection.GridDataProjection;

public interface VtigerServices {
    String iniciarProcessoCotacao(String raChave);

    String criarCotacao(String raSummary, String raChave, String displayName, GridDataProjection gridData);
}
