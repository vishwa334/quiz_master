package com.project.quizmasterbackend.email.provider;

import jakarta.mail.internet.InternetAddress;

import java.io.UnsupportedEncodingException;

final class MailAddresses {

    private MailAddresses() {
    }

    /** RFC 5322 "Name &lt;address&gt;" (name quoted/encoded when needed); just the address when there is no name. */
    static String format(String address, String name) {
        if (name == null || name.isBlank()) return address;
        try {
            return new InternetAddress(address, name, "UTF-8").toString();
        } catch (UnsupportedEncodingException e) {
            return address;
        }
    }
}
