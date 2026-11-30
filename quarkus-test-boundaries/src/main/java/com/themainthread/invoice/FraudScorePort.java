package com.themainthread.invoice;

public interface FraudScorePort {

    double score(String vendor);
}
