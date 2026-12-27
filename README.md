# PanamaMatrix – Quantitative Pricing Engine

See the [Week 1 audit, architecture, commands and progress](docs/week-1.md).

Week 2 uses JDK 25 and the incubating Vector API. See the [Week 2 execution checklist](docs/week-2.md) for setup, verification and remaining phases.

Week 3 adds off-heap market ingestion, batch Black–Scholes pricing and Greeks. See the [Week 3 implementation guide](docs/week-3.md) for conventions, tests and benchmark commands.

## 1. Project Overview

PanamaMatrix is a Java-based quantitative pricing engine designed to calculate European Call and Put option prices using the Black–Scholes mathematical model.

The application calculates option prices and their corresponding Greeks, including Delta, Gamma, Vega, Theta, and Rho.

The initial implementation provides a scalar pricing baseline. Future development stages will introduce off-heap memory management using the Java Foreign Function and Memory (FFM) API, Vector API optimization, Monte Carlo simulation, and performance benchmarking.

## 2. Technologies Used

- Java Development Kit (JDK) 25
- Apache Maven 3.10.2
- JUnit 5
- Black–Scholes Pricing Model
- Java Foreign Function and Memory API (planned)
- Java Vector API (planned)
- JMH Benchmarking (planned)

## 3. System Requirements

Before running the application, install:

1. Java JDK 25
2. Apache Maven 3.9 or later
3. Windows 10 or Windows 11 (64-bit)
4. Command Prompt or PowerShell

Verify the installations:

```cmd
java -version
javac -version
mvn -version


## 5. How to Start the Application

Follow these steps to execute the PanamaMatrix application.

### Step 1: Open the Project Folder

Open Command Prompt and navigate to the project directory:

```

### Step 2: Verify Java and Maven

Execute:

```cmd
java -version
javac -version
mvn -version
```

Ensure that Java 25 and Maven are correctly configured.

### Step 3: Clean and Test the Project

Run:

```cmd
mvn clean test
```

This command cleans previous build files, compiles the source code, and executes JUnit test cases.

### Step 4: Build the Application

Run:

```cmd
mvn package
```

Maven compiles the application, runs the tests, and generates the build output inside the `target` directory.

### Step 5: Run the Application

Execute:

```cmd
java -cp target\classes com.panamatrix.App
```

The application will start and display the calculated option prices and Greeks in the Command Prompt.

## 6. Sample Input Parameters

The application uses the following example:

| Parameter | Value | Description |
|---|---:|---|
| Spot Price (S) | 100.00 | Current underlying asset price |
| Strike Price (K) | 100.00 | Option exercise price |
| Time (T) | 1.0 | Time to maturity in years |
| Risk-Free Rate (r) | 0.05 | Annual continuously compounded rate |
| Volatility (σ) | 0.20 | Annualized volatility |

## 7. Sample Output

```text
Call price: 10.45057562
Put price:  5.57351807
Call delta: 0.63683059
Put delta:  -0.36316941
Gamma:      0.01876202
Vega:       37.52403469
Call theta: -6.41402764
Put theta:  -1.65788052
Call rho:   53.23248343
Put rho:    -41.89045902
```

*Note: Small differences from reference values can occur because of the numerical approximation used for the standard normal cumulative distribution function.*

## 8. Running Unit Tests

To execute the unit tests independently, use:

```cmd
mvn test
```

The tests verify:
- Standard Black–Scholes reference values.
- Call and Put option pricing.
- Calculation of option Greeks.
- Input validation.
- Rejection of invalid parameters.

A successful execution displays:

```text
BUILD SUCCESS
```

## 9. Mathematical Model

The initial version implements the Black–Scholes model for European options without dividends.

The model calculates:

- European Call Option Price
- European Put Option Price
- Call Delta and Put Delta
- Gamma
- Vega
- Call Theta and Put Theta
- Call Rho and Put Rho

### Model Assumptions

- European-style options.
- No dividend payments.
- Continuously compounded risk-free interest rate.
- Annualized volatility.
- Time to maturity expressed in years.

Theta is reported per year. Vega and Rho represent sensitivities to a 1.00 absolute change in volatility and interest rate, respectively.

## 10. Troubleshooting

**Problem 1: Java is not recognized**

Solution: Configure `JAVA_HOME` and add the JDK `bin` directory to the Windows PATH variable.

**Problem 2: Maven is not recognized**

Solution: Add the Maven `bin` directory to the Windows PATH variable and reopen Command Prompt.

**Problem 3: Build failure**

Solution: Check the error messages and verify the Java and Maven versions. Ensure that the required dependencies can be downloaded.

**Problem 4: Application class not found**

Solution: Run the build command first:

```cmd
mvn clean package
```

Then execute:

```cmd
java -cp target\classes com.panamatrix.App
```

## 11. Future Enhancements

The planned development stages include:

1. Off-heap memory allocation using the Java FFM API.
2. Vectorized calculations using the Java Vector API.
3. Monte Carlo option pricing simulation.
4. JMH-based performance benchmarking.
5. Comparison of scalar, off-heap, and vectorized implementations.
6. Performance analysis and optimization.

## 12. Conclusion

PanamaMatrix establishes a working Java 25 scalar Black–Scholes pricing baseline with input validation, option pricing, Greek calculations, and automated unit testing. This implementation provides the foundation for subsequent memory and computational performance optimization.

## Commands
java -cp target/classes com.panamatrix.server.PanamaServer
