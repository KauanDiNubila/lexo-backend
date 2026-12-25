package app.lexo.application.port.in;

import app.lexo.common.error.InvalidDataException;
import app.lexo.domain.InvoiceData;

import java.math.BigDecimal;

final class InvoiceInput {

    private static final int MAX_INTEGER_DIGITS = 10;
    private static final int MAX_DECIMALS = 2;

    private InvoiceInput() {
    }

    static void requireValid(InvoiceData data) {
        if (data.description() == null || data.description().isBlank()) {
            throw new InvalidDataException("Descri\u00e7\u00e3o \u00e9 obrigat\u00f3ria");
        }
        if (data.amount() == null || data.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidDataException("Valor deve ser maior que zero");
        }
        if (data.amount().scale() > MAX_DECIMALS
                || (long) data.amount().precision() - data.amount().scale() > MAX_INTEGER_DIGITS) {
            throw new InvalidDataException(
                    "Valor deve ter no m\u00e1ximo 10 d\u00edgitos inteiros e 2 casas decimais");
        }
        if (data.dueDate() == null) {
            throw new InvalidDataException("Vencimento \u00e9 obrigat\u00f3rio");
        }
    }
}
