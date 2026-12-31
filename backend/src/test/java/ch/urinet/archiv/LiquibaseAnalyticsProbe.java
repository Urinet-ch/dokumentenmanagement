package ch.urinet.archiv;

import liquibase.analytics.configuration.AnalyticsArgs;

public final class LiquibaseAnalyticsProbe {
    private LiquibaseAnalyticsProbe() {
    }

    public static void main(String[] args) throws ClassNotFoundException {
        Class.forName(ArchivMain.class.getName(), true, ArchivMain.class.getClassLoader());
        System.out.println(AnalyticsArgs.ENABLED.getCurrentValue());
    }
}
