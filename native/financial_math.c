#include "financial_math.h"
#include <math.h>
#include <stddef.h>

double financial_discount_factor(double rate, double years) {
    if (!isfinite(rate) || !isfinite(years) || years < 0.0) return NAN;
    double result = exp(-rate * years);
    return isfinite(result) ? result : NAN;
}

int financial_discounted_payoffs(
    const double *normals, uint64_t count, double spot, double strike,
    double drift, double diffusion, double discount, int type, double *output) {
    if (!normals || !output || count == 0 || count > SIZE_MAX / sizeof(double)
        || !isfinite(spot) || spot <= 0.0 || !isfinite(strike) || strike <= 0.0
        || !isfinite(drift) || !isfinite(diffusion) || diffusion < 0.0
        || !isfinite(discount) || discount < 0.0 || (type != 0 && type != 1)) return -1;
    for (uint64_t i = 0; i < count; ++i) {
        double terminal = spot * exp(drift + diffusion * normals[i]);
        double intrinsic = type == 1 ? terminal - strike : strike - terminal;
        double payoff = discount * fmax(intrinsic, 0.0);
        if (!isfinite(normals[i]) || !isfinite(terminal) || !isfinite(payoff)) return -2;
        output[i] = payoff;
    }
    return 0;
}
