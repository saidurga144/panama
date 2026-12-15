package com.panamatrix.api;

import com.panamatrix.pricing.BlackScholesPricer;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.pricing.OptionPricesAndGreeks;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST endpoint for Black-Scholes option pricing.
 *
 * POST /api/price
 * Body: { "spot": 100, "strike": 100, "yearsToMaturity": 1.0,
 *         "riskFreeRate": 0.05, "volatility": 0.20 }
 */
@RestController
@RequestMapping("/api")
public class PricingController {

    @PostMapping("/price")
    public ResponseEntity<?> price(@RequestBody PriceRequest req) {
        try {
            OptionInputs inputs = new OptionInputs(
                    req.spot(),
                    req.strike(),
                    req.yearsToMaturity(),
                    req.riskFreeRate(),
                    req.volatility()
            );
            OptionPricesAndGreeks result = BlackScholesPricer.price(inputs);
            return ResponseEntity.ok(new PriceResponse(result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ── Request / Response records ────────────────────────────────────────

    public record PriceRequest(
            double spot,
            double strike,
            double yearsToMaturity,
            double riskFreeRate,
            double volatility) {
    }

    public record PriceResponse(
            double callPrice,
            double putPrice,
            double callDelta,
            double putDelta,
            double gamma,
            double vega,
            double callTheta,
            double putTheta,
            double callRho,
            double putRho) {

        PriceResponse(OptionPricesAndGreeks g) {
            this(g.callPrice(), g.putPrice(),
                    g.callDelta(), g.putDelta(),
                    g.gamma(), g.vega(),
                    g.callTheta(), g.putTheta(),
                    g.callRho(), g.putRho());
        }
    }
}
