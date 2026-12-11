package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.DokumentartVorlage;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MandantMigrationTest {

    @Test
    void restoreErneuertRegisterrechtVorDemLesen() {
        TestDatenbank datenbank = new TestDatenbank();
        datenbank.registerRechtFehlt = true;
        MandantMigration migration = migration(datenbank, List.of(mandant("urinet", "m_urinet")));

        assertThat(migration.aktiveMigrieren()).isEqualTo(1);
        assertThat(datenbank.migrierteSchemas).containsExactly("m_urinet");
    }

    @Test
    void abweichendesRegisterSchemaBrichtVorJederMigrationAb() {
        TestDatenbank datenbank = new TestDatenbank();
        MandantMigration migration = migration(datenbank, List.of(
                mandant("urinet", "m_urinet"),
                mandant("vhf-gsk", "abweichend")));

        assertThatThrownBy(migration::aktiveMigrieren)
                .isInstanceOfSatisfying(MandantFehler.class, fehler ->
                        assertThat(fehler.grund()).isEqualTo(MandantFehler.Grund.SCHEMA_ABWEICHUNG))
                .hasMessage("Schema im Register stimmt nicht mit dem Mandant-Code überein; Start abgebrochen (Mandant vhf-gsk)");
        assertThat(datenbank.migrierteSchemas).isEmpty();
        assertThat(datenbank.gemeinsameBerechtigungen).isEqualTo(1);
    }

    @Test
    void passendeRegisterSchemasWerdenFuerAlleMandantenMigriertUndGeprueft() {
        TestDatenbank datenbank = new TestDatenbank();
        List<String> gepruefteSchemas = new ArrayList<>();
        MandantMigration migration = migration(datenbank, List.of(
                mandant("urinet", "m_urinet"),
                mandant("vhf-gsk", "m_vhf_gsk")), gepruefteSchemas);

        assertThat(migration.aktiveMigrieren()).isEqualTo(2);
        assertThat(datenbank.migrierteSchemas).containsExactly("m_urinet", "m_vhf_gsk");
        assertThat(datenbank.gepruefteChangelogs)
                .containsExactly("public", "m_urinet", "m_vhf_gsk", "m_urinet", "m_vhf_gsk");
        assertThat(gepruefteSchemas).containsExactly("m_urinet", "m_vhf_gsk");
        assertThat(datenbank.gemeinsameBerechtigungen).isEqualTo(1);
    }

    @Test
    void fehlenderLiquibaseStandBrichtVorBereitschaftUndSchemaPruefungAb() {
        TestDatenbank datenbank = new TestDatenbank();
        datenbank.changelogFehlt = true;
        List<String> gepruefteSchemas = new ArrayList<>();
        MandantMigration migration = migration(datenbank, List.of(mandant("urinet", "m_urinet")), gepruefteSchemas);

        assertThatThrownBy(migration::aktivePruefen)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Changeset fehlt");
        assertThat(datenbank.gepruefteChangelogs).containsExactly("public");
        assertThat(gepruefteSchemas).isEmpty();
    }

    @Test
    void abweichendesRegisterSchemaBrichtAuchDiePruefungVorSchemazugriffAb() {
        List<String> gepruefteSchemas = new ArrayList<>();
        MandantMigration migration = migration(new TestDatenbank(),
                List.of(mandant("urinet", "abweichend")), gepruefteSchemas);

        assertThatThrownBy(migration::aktivePruefen)
                .isInstanceOf(MandantFehler.class)
                .hasMessageContaining("Schema im Register stimmt nicht");
        assertThat(gepruefteSchemas).isEmpty();
    }

    private static MandantMigration migration(TestDatenbank datenbank, List<Mandant> mandanten) {
        return migration(datenbank, mandanten, new ArrayList<>());
    }

    private static MandantMigration migration(TestDatenbank datenbank, List<Mandant> mandanten,
                                               List<String> gepruefteSchemas) {
        MandantRegister register = new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return false;
            }

            @Override
            public void eintragen(Mandant mandant) {
            }

            @Override
            public List<Mandant> aktive() {
                if (datenbank.gemeinsameBerechtigungen == 0 && datenbank.registerRechtFehlt) {
                    throw new IllegalStateException("Registerrecht fehlt");
                }
                return mandanten;
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                return Optional.empty();
            }
        };
        return new MandantMigration(register, datenbank, gepruefteSchemas::add);
    }

    private static Mandant mandant(String code, String schema) {
        return new Mandant(new MandantCode(code), "Test", schema, "bucket",
                Geschaeftsjahresende.STANDARD, true);
    }

    private static final class TestDatenbank implements MandantDatenbank {
        private final List<String> migrierteSchemas = new ArrayList<>();
        private final List<String> gepruefteChangelogs = new ArrayList<>();
        private int gemeinsameBerechtigungen;
        private boolean changelogFehlt;
        private boolean registerRechtFehlt;

        @Override
        public void schemaAnlegen(String schema) {
        }

        @Override
        public void schemaMigrieren(String schema) {
            migrierteSchemas.add(schema);
        }

        @Override
        public boolean schemaVorhanden(String schema) {
            return true;
        }

        @Override
        public void schemaEntfernen(String schema) {
        }

        @Override
        public void dokumentartenEinspielen(String schema, List<DokumentartVorlage> arten) {
        }

        @Override
        public void regelnEinspielen(String schema) {
        }

        @Override
        public void konfigurationSeedAnlegen(String schema) {
        }

        @Override
        public void gemeinsamesSchemaBerechtigen() {
            gemeinsameBerechtigungen++;
        }

        @Override
        public void migrationenPruefen(String schema) {
            gepruefteChangelogs.add(schema);
            if (changelogFehlt) {
                throw new IllegalStateException("Changeset fehlt");
            }
        }
    }
}
