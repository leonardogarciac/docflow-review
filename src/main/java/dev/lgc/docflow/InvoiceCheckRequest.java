package dev.lgc.docflow;

import java.math.BigDecimal;

/**
 * Importes de una factura a comprobar. {@code taxRate} es un porcentaje
 * ({@code 21}, no {@code 0.21}). Los importes pueden llegar como cadenas
 * decimales ({@code "1210.00"}) o como números JSON.
 */
record InvoiceCheckRequest(BigDecimal subtotal, BigDecimal taxRate, BigDecimal taxAmount, BigDecimal total) {
}
