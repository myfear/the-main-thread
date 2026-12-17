package com.example.json;

public final class Views {
    private Views() {
    }

    public interface Public {
    }

    public interface Authenticated extends Public {
    }

    public interface PremiumFeature {
    }

    public interface AdminFeature extends Authenticated {
    }

    public interface Subscriber extends Authenticated, PremiumFeature {
    }

    public interface Admin extends AdminFeature, PremiumFeature {
    }
}
