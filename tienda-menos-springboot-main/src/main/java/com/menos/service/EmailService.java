package com.menos.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    public void enviarCorreoConfirmacion(String destinatario, String nombre, String token) {
        String enlace = "http://localhost:8080/confirmar?token=" + token;

        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setTo(destinatario);
        mensaje.setSubject("Confirma tu cuenta - Tienda Menos");
        mensaje.setText("Hola " + nombre + ",\n\n"
                + "Gracias por registrarte. Activa tu cuenta ingresando al siguiente enlace:\n"
                + enlace + "\n\n"
                + "Si no solicitaste este registro, ignora este correo.");

        mailSender.send(mensaje);
    }
}