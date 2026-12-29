package com.panamatrix;

import com.panamatrix.pricing.BlackScholesPricer;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.pricing.OptionPricesAndGreeks;
import com.panamatrix.server.PanamaServer;
import com.panamatrix.cli.PanamaCli;

import java.io.IOException;

/** Small runnable example for the scalar baseline and optional HTTP server. */
public final class App {
    private App() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0 && "--server".equals(args[0])) {
            String[] serverArgs = args.length > 1 ? new String[]{args[1]} : new String[0];
            PanamaServer.main(serverArgs);
            return;
        }
        if (args.length > 0) {
            int status = PanamaCli.run(args, System.out, System.err);
            if (status != 0) System.exit(status);
            return;
        }

        // Example only: S=100, K=100, T=1 year, r=5%, volatility=20%.
        OptionInputs inputs = new OptionInputs(100.0, 100.0, 1.0, 0.05, 0.20);
        OptionPricesAndGreeks result = BlackScholesPricer.price(inputs);

        System.out.printf("Call price: %.8f%n", result.callPrice());
        System.out.printf("Put price:  %.8f%n", result.putPrice());
        System.out.printf("Call delta: %.8f%n", result.callDelta());
        System.out.printf("Put delta:  %.8f%n", result.putDelta());
        System.out.printf("Gamma:      %.8f%n", result.gamma());
        System.out.printf("Vega:       %.8f%n", result.vega());
        System.out.printf("Call theta: %.8f%n", result.callTheta());
        System.out.printf("Put theta:  %.8f%n", result.putTheta());
        System.out.printf("Call rho:   %.8f%n", result.callRho());
        System.out.printf("Put rho:    %.8f%n", result.putRho());
    }
}
