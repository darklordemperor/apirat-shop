package com.apirat.shop.user.application.port;

public interface Mailer {

    /** @throws MailNotSentException when the mail server did not take it */
    void send(String to, String subject, String text);

    class MailNotSentException extends RuntimeException {

        public MailNotSentException(Throwable cause) {
            super(cause);
        }
    }
}
