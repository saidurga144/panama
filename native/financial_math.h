#ifndef FINANCIAL_MATH_H
#define FINANCIAL_MATH_H

#include <stdint.h>

#if defined(_WIN32)
#define FINANCIAL_API __declspec(dllexport)
#else
#define FINANCIAL_API __attribute__((visibility("default")))
#endif

/* Return NAN for invalid inputs or a non-finite result. */
FINANCIAL_API double financial_discount_factor(double rate, double years);

/* type is 1 for a call and 0 for a put. Returns 0 on success,
   -1 for invalid arguments and -2 for non-finite results.
   The caller owns both arrays. Output may be partially written on error. */
FINANCIAL_API int financial_discounted_payoffs(
    const double *normals, uint64_t count, double spot, double strike,
    double drift, double diffusion, double discount, int type, double *output);

#endif
