package com.project.quizmasterbackend.payments;

/** Which payment gateway handled a payment. DEMO moves no money (development and demos only). */
public enum GatewayType {
    STRIPE, DEMO
}
