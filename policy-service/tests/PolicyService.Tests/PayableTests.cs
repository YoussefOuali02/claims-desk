using System.Globalization;
using PolicyService.Domain;

namespace PolicyService.Tests;

public class PayableTests
{
    [Theory]
    [InlineData("600", "150", "10000", "450")]
    [InlineData("100", "150", "10000", "0")]
    [InlineData("150", "150", "10000", "0")]
    [InlineData("12000", "150", "10000", "10000")]
    [InlineData("150.01", "150", "10000", "0.01")]
    public void TakesOffTheExcessThenAppliesTheLimit(string approved, string excess, string limit, string payable)
    {
        Assert.Equal(Money(payable), Payout.Payable(Money(approved), Money(excess), Money(limit)));
    }

    private static decimal Money(string value) => decimal.Parse(value, CultureInfo.InvariantCulture);
}
