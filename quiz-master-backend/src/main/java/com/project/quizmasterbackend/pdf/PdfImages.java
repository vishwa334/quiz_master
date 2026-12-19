package com.project.quizmasterbackend.pdf;

/**
 * The pictures of one document, as stored (PNG or JPEG bytes; null = none): the issuer's logo (null = draw the Quiz Master mark),
 * the student's photo (null = initials in a box). WebP images cannot be embedded and are passed as null by the caller.
 */
public record PdfImages(byte[] logo, byte[] photo) {

    public static final PdfImages NONE = new PdfImages(null, null);
}
