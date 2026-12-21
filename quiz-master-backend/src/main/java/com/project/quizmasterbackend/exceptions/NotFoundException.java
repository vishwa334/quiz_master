package com.project.quizmasterbackend.exceptions;

public class NotFoundException extends RuntimeException {
    public NotFoundException(String what, Object id) {
        super(what + " with id : " + id + ", doesn't exists");
    }
}
