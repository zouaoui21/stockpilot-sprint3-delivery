package com.stockpilot.purchasing.state;

import com.stockpilot.service.BusinessRuleException;

public class IllegalTransitionException extends BusinessRuleException {
    public IllegalTransitionException(String message) {
        super(message);
    }
}
