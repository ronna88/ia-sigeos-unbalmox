package com.suxberger.jira.services.impl;

import com.suxberger.jira.services.NotificacaoService;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class NotificacaoServiceImpl implements NotificacaoService {


    @Override
    public void notificacao(String telefone, String mensagem) {
            // Aqui você pode implementar a lógica para enviar a notificação, por exemplo, usando um serviço de SMS ou WhatsApp.
            // Exemplo fictício:
            System.out.println("Enviando notificação para " + telefone + ": " + mensagem);
    }
}
