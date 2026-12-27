package com.panamatrix.pricing;

import com.panamatrix.greeks.GreeksEngine;

/** Week 1 API, backed by the shared pricing and Greeks engines. */
public final class BlackScholesPricer {
    private BlackScholesPricer() {}

    public static OptionPricesAndGreeks price(OptionInputs inputs) {
        double s = inputs.spot(), k = inputs.strike(), t = inputs.yearsToMaturity();
        double r = inputs.riskFreeRate(), v = inputs.volatility();
        var prices = BlackScholesEngine.price(s, k, t, r, v);
        var greeks = GreeksEngine.calculate(s, k, t, r, v, prices);
        return new OptionPricesAndGreeks(prices.callPrice(), prices.putPrice(),
                greeks.callDelta(), greeks.putDelta(), greeks.gamma(), greeks.callVega(),
                greeks.callTheta(), greeks.putTheta(), greeks.callRho(), greeks.putRho());
    }
}
