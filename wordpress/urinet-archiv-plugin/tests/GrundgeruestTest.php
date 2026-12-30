<?php

final class GrundgeruestTest extends WP_UnitTestCase {
	private string $token;

	public function set_up(): void {
		parent::set_up();
		$this->token = 'synthetisch-' . bin2hex( random_bytes( 8 ) );
		update_option(
			Urinet_Archiv_Einstellungen::OPTION,
			array(
				'url'              => 'https://example.invalid',
				'lese_schluessel'  => Urinet_Archiv_Einstellungen::verschluesseln( $this->token ),
				'cache_minuten'    => 10,
				'rolle_mitglieder' => 'subscriber',
				'rolle_vorstand'   => 'editor',
			)
		);
	}

	public function test_ipv6_client_hash_beruecksichtigt_nur_das_64_praefix(): void {
		$client_hash = new ReflectionMethod( Urinet_Archiv_Client::class, 'client_hash' );
		$client_hash->setAccessible( true );
		$hatte_ip = array_key_exists( 'REMOTE_ADDR', $_SERVER );
		$alte_ip  = isset( $_SERVER['REMOTE_ADDR'] ) ? sanitize_text_field( wp_unslash( $_SERVER['REMOTE_ADDR'] ) ) : null;
		try {
			$_SERVER['REMOTE_ADDR'] = '2001:db8:1234:5678::1';
			$erste                  = $client_hash->invoke( null );
			$_SERVER['REMOTE_ADDR'] = '2001:db8:1234:5678:ffff:ffff:ffff:ffff';
			$zweite                 = $client_hash->invoke( null );
			$_SERVER['REMOTE_ADDR'] = '2001:db8:1234:5679::1';
			$andere                 = $client_hash->invoke( null );

			$this->assertSame( $erste, $zweite );
			$this->assertNotSame( $erste, $andere );

			$_SERVER['REMOTE_ADDR'] = '::ffff:192.0.2.1';
			$ipv4_erste             = $client_hash->invoke( null );
			$_SERVER['REMOTE_ADDR'] = '::ffff:192.0.2.2';
			$ipv4_zweite            = $client_hash->invoke( null );
			$this->assertNotSame( $ipv4_erste, $ipv4_zweite );
			$_SERVER['REMOTE_ADDR'] = '192.0.2.1';
			$this->assertSame( $ipv4_erste, $client_hash->invoke( null ) );
			$_SERVER['REMOTE_ADDR'] = '2001:0DB8:1234:5678:0000:0000:0000:0001';
			$this->assertSame( $erste, $client_hash->invoke( null ) );
		} finally {
			if ( $hatte_ip ) {
				$_SERVER['REMOTE_ADDR'] = $alte_ip;
			} else {
				unset( $_SERVER['REMOTE_ADDR'] );
			}
		}
	}

	public function test_proxy_header_wird_nur_fuer_einen_vertrauenswuerdigen_proxy_verwendet(): void {
		$client_hash = new ReflectionMethod( Urinet_Archiv_Client::class, 'client_hash' );
		$client_hash->setAccessible( true );
		$hatte_peer                = array_key_exists( 'REMOTE_ADDR', $_SERVER );
		$alter_peer                = isset( $_SERVER['REMOTE_ADDR'] ) && is_string( $_SERVER['REMOTE_ADDR'] )
			? sanitize_text_field( wp_unslash( $_SERVER['REMOTE_ADDR'] ) ) // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized -- Controlled synthetic test address.
			: null;
		$hatte_header              = array_key_exists( 'HTTP_X_REAL_IP', $_SERVER );
		$alter_header              = isset( $_SERVER['HTTP_X_REAL_IP'] ) && is_string( $_SERVER['HTTP_X_REAL_IP'] )
			? sanitize_text_field( wp_unslash( $_SERVER['HTTP_X_REAL_IP'] ) ) // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized -- Controlled synthetic test header.
			: null;
		$_SERVER['REMOTE_ADDR']    = '192.0.2.10';
		$_SERVER['HTTP_X_REAL_IP'] = '198.51.100.10';
		$proxy_header              = static fn() => 'HTTP_X_REAL_IP';
		$proxy_adressen            = static fn() => array( '192.0.2.10' );

		try {
			$ohne_trust                = $client_hash->invoke( null );
			$_SERVER['HTTP_X_REAL_IP'] = '198.51.100.11';
			$this->assertSame( $ohne_trust, $client_hash->invoke( null ) );

			add_filter( 'urinet_archiv_client_ip_header', $proxy_header );
			add_filter( 'urinet_archiv_vertrauenswuerdige_proxies', $proxy_adressen );
			$mit_trust                 = $client_hash->invoke( null );
			$_SERVER['HTTP_X_REAL_IP'] = '198.51.100.12';
			$this->assertNotSame( $mit_trust, $client_hash->invoke( null ) );

			$_SERVER['HTTP_X_REAL_IP'] = '198.51.100.12, 198.51.100.10';
			$this->assertSame( $ohne_trust, $client_hash->invoke( null ) );
			foreach ( array( '', 'nicht-eine-ip', '192.0.2.1:443' ) as $ungueltig ) {
				$_SERVER['HTTP_X_REAL_IP'] = $ungueltig;
				$this->assertSame( $ohne_trust, $client_hash->invoke( null ) );
			}
			unset( $_SERVER['HTTP_X_REAL_IP'] );
			$this->assertSame( $ohne_trust, $client_hash->invoke( null ) );

			$_SERVER['HTTP_X_REAL_IP'] = '2001:db8:1234:5678::1';
			$ipv6_erste                = $client_hash->invoke( null );
			$_SERVER['HTTP_X_REAL_IP'] = '2001:db8:1234:5678:ffff:ffff:ffff:ffff';
			$this->assertSame( $ipv6_erste, $client_hash->invoke( null ) );
			$_SERVER['HTTP_X_REAL_IP'] = '2001:db8:1234:5679::1';
			$this->assertNotSame( $ipv6_erste, $client_hash->invoke( null ) );
		} finally {
			remove_filter( 'urinet_archiv_client_ip_header', $proxy_header );
			remove_filter( 'urinet_archiv_vertrauenswuerdige_proxies', $proxy_adressen );
			if ( $hatte_peer ) {
				$_SERVER['REMOTE_ADDR'] = $alter_peer;
			} else {
				unset( $_SERVER['REMOTE_ADDR'] );
			}
			if ( $hatte_header ) {
				$_SERVER['HTTP_X_REAL_IP'] = $alter_header;
			} else {
				unset( $_SERVER['HTTP_X_REAL_IP'] );
			}
		}
	}

	public function test_shortcodes_und_bloecke_sind_registriert(): void {
		foreach ( array( 'urinet_archiv_liste', 'urinet_archiv_suche', 'urinet_chatbot' ) as $shortcode ) {
			$this->assertTrue( shortcode_exists( $shortcode ), $shortcode );
		}

		$bloecke = WP_Block_Type_Registry::get_instance();
		foreach ( array( 'liste', 'suche', 'chatbot' ) as $block ) {
			$this->assertTrue( $bloecke->is_registered( 'urinet-archiv/' . $block ), $block );
		}
	}

	public function test_mindestversion_deckt_tabellenplatzhalter_ab(): void {
		global $wpdb;

		$kopf = get_file_data( dirname( __DIR__ ) . '/urinet-archiv.php', array( 'wordpress' => 'Requires at least' ) );
		$this->assertTrue( $wpdb->has_cap( 'identifier_placeholders' ) );
		$this->assertGreaterThanOrEqual( 0, version_compare( $kopf['wordpress'], '6.2' ) );
	}

	public function test_archiv_anfragen_folgen_keinen_weiterleitungen(): void {
		$anfragen = array();
		$mock     = static function ( $preempt, $args, $url ) use ( &$anfragen ) {
			$anfragen[] = array( $url, $args );
			return array(
				'response' => array( 'code' => 307 ),
				'headers'  => array( 'location' => 'https://fremd.example.invalid/ziel' ),
				'body'     => '',
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$this->assertWPError( Urinet_Archiv_Client::chat( 'Synthetische Frage' ) );
			$this->assertWPError( Urinet_Archiv_Client::anfrage( 'lesen', 'GET', 'dokumente' ) );
			$this->assertCount( 2, $anfragen );
			foreach ( $anfragen as $anfrage ) {
				$this->assertStringStartsWith( 'https://example.invalid/', $anfrage[0] );
				$this->assertSame( 0, $anfrage[1]['redirection'] );
				$this->assertSame( 'Bearer ' . $this->token, $anfrage[1]['headers']['Authorization'] );
			}
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
	}

	public function test_archiv_anfragen_begrenzen_zeit_und_antwortgroesse(): void {
		$anfrage = null;
		$mock    = static function ( $preempt, $args ) use ( &$anfrage ) {
			$anfrage = $args;
			return new WP_Error( 'http_request_failed', 'Synthetischer Zeitüberschritt.' );
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$antwort = Urinet_Archiv_Client::lesen( 'dokumente' );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
		$this->assertWPError( $antwort );
		$this->assertSame( 30, $anfrage['timeout'] );
		$this->assertSame( 1048576, $anfrage['limit_response_size'] );
		$this->assertStringNotContainsString( 'Zeitüberschritt', $antwort->get_error_message() );
	}

	public function test_verschluesselung_und_keine_ausgabe_des_schluessels(): void {
		$werte = Urinet_Archiv_Einstellungen::werte();
		$this->assertStringNotContainsString( $this->token, $werte['lese_schluessel'] );
		$this->assertSame( $this->token, Urinet_Archiv_Einstellungen::entschluesseln( $werte['lese_schluessel'] ) );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'administrator' ) ) );
		ob_start();
		Urinet_Archiv_Einstellungen::seite();
		$html = ob_get_clean();
		$this->assertStringNotContainsString( $this->token, $html );
		$this->assertStringNotContainsString( $werte['lese_schluessel'], $html );
	}

	public function test_rollenname_bleibt_text_auf_der_einstellungsseite(): void {
		add_role( 'synthetische_rolle', 'Probe <img src="https://example.invalid/bild">', array() );
		try {
			wp_set_current_user( self::factory()->user->create( array( 'role' => 'administrator' ) ) );
			ob_start();
			Urinet_Archiv_Einstellungen::seite();
			$html = ob_get_clean();
			$this->assertStringContainsString( 'Probe &lt;img', $html );
			$this->assertStringNotContainsString( '<img src=', $html );
			$this->assertStringNotContainsString( $this->token, $html );
		} finally {
			remove_role( 'synthetische_rolle' );
		}
	}

	/**
	 * WordPress terminates wp_send_json_error() outside an AJAX request.
	 *
	 * @runInSeparateProcess
	 * @preserveGlobalState disabled
	 */
	public function test_einstellungsseite_und_speichern_verweigern_nichtadministratoren(): void {
		if ( ! defined( 'DOING_AJAX' ) ) {
			define( 'DOING_AJAX', true );
		}
		$vorher         = Urinet_Archiv_Einstellungen::werte();
		$wp_die_handler = static function () {
			return static function ( $meldung, $titel, $argumente ) {
				throw new RuntimeException( 'wp_die', (int) ( $argumente['response'] ?? 0 ) );
			};
		};
		$status_codes   = array();
		$status_filter  = static function ( $kopf, $code ) use ( &$status_codes ) {
			$status_codes[] = $code;
			return $kopf;
		};
		$mitglied       = self::factory()->user->create( array( 'role' => 'subscriber' ) );
		wp_set_current_user( $mitglied );
		add_filter( 'wp_die_handler', $wp_die_handler );
		add_filter( 'wp_die_ajax_handler', $wp_die_handler );
		add_filter( 'wp_die_json_handler', $wp_die_handler );
		add_filter( 'status_header', $status_filter, 10, 2 );
		ob_start();
		try {
			try {
				Urinet_Archiv_Einstellungen::seite();
				$this->fail( 'Die Einstellungsseite darf für Mitglieder nicht ausgegeben werden.' );
			} catch ( RuntimeException $fehler ) {
				$this->assertSame( 'wp_die', $fehler->getMessage() );
			}

			try {
				Urinet_Archiv_Einstellungen::speichern();
				$this->fail( 'Mitglieder dürfen Einstellungen nicht speichern.' );
			} catch ( RuntimeException $fehler ) {
				$this->assertSame( 'wp_die', $fehler->getMessage() );
			}
			$this->assertContains( 403, $status_codes );
			$this->assertSame( $vorher, Urinet_Archiv_Einstellungen::werte() );
		} finally {
			ob_end_clean();
			remove_filter( 'wp_die_handler', $wp_die_handler );
			remove_filter( 'wp_die_ajax_handler', $wp_die_handler );
			remove_filter( 'wp_die_json_handler', $wp_die_handler );
			remove_filter( 'status_header', $status_filter, 10 );
		}
	}

	/**
	 * Prüft die Bindung des Nonce an das Dokument.
	 *
	 * @group mf-16
	 */
	public function test_dateiansicht_prueft_den_dokumentbezogenen_nonce(): void {
		$werte                           = Urinet_Archiv_Einstellungen::werte();
		$werte['erfassung_schluessel']   = Urinet_Archiv_Einstellungen::verschluesseln( 'synthetisch-erfassung' );
		$werte['rolle_geschaeftsstelle'] = 'editor';
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'editor' ) ) );

		$id      = '00000000-0000-4000-8000-000000000001';
		$andere  = '00000000-0000-4000-8000-000000000002';
		$handler = static function () {
			return static function ( $meldung, $titel, $argumente ) {
				throw new RuntimeException( 'Seitenantwort', (int) $argumente['response'] );
			};
		};
		$mock    = static function () {
			return new WP_Error( 'test', 'Synthetischer Ausfall' );
		};
		add_filter( 'wp_die_handler', $handler );
		add_filter( 'pre_http_request', $mock );
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Direkter Seitentest.
		$vorher = $_GET;
		try {
			foreach ( array(
				array( '', 403 ),
				array( wp_create_nonce( 'urinet_archiv_datei_' . $andere ), 403 ),
				array( wp_create_nonce( 'urinet_archiv_datei_' . $id ), 503 ),
			) as $fall ) {
				$_GET = array(
					'dokument' => $id,
					'aktion'   => 'datei',
					'_wpnonce' => $fall[0],
				);
				try {
					Urinet_Archiv_Erfassung::seite();
					$this->fail( 'Eine Seitenantwort wurde erwartet.' );
				} catch ( RuntimeException $fehler ) {
					$this->assertSame( $fall[1], $fehler->getCode() );
				}
			}
		} finally {
			$_GET = $vorher;
			remove_filter( 'wp_die_handler', $handler );
			remove_filter( 'pre_http_request', $mock );
		}
	}

	/**
	 * Prüft die Berechtigung vor dem Dateizugriff.
	 *
	 * @group mf-16
	 */
	public function test_dateiansicht_verweigert_fremde_rolle_auch_mit_gueltigem_nonce(): void {
		$werte                           = Urinet_Archiv_Einstellungen::werte();
		$werte['erfassung_schluessel']   = Urinet_Archiv_Einstellungen::verschluesseln( 'synthetisch-erfassung' );
		$werte['rolle_geschaeftsstelle'] = 'editor';
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'subscriber' ) ) );

		$id             = '00000000-0000-4000-8000-000000000001';
		$anfragen       = 0;
		$wp_die_meldung = '';
		$handler        = static function () use ( &$wp_die_meldung ) {
			return static function ( $meldung, $titel, $argumente ) use ( &$wp_die_meldung ) {
				$wp_die_meldung = (string) $meldung;
				throw new RuntimeException( 'Seitenantwort', (int) $argumente['response'] );
			};
		};
		$mock           = static function () use ( &$anfragen ) {
			++$anfragen;
			return new WP_Error( 'test', 'Synthetischer Ausfall' );
		};
		add_filter( 'wp_die_handler', $handler );
		add_filter( 'pre_http_request', $mock );
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Direkter Seitentest.
		$vorher = $_GET;
		try {
			$_GET = array(
				'dokument' => $id,
				'aktion'   => 'datei',
				'_wpnonce' => wp_create_nonce( 'urinet_archiv_datei_' . $id ),
			);
			try {
				Urinet_Archiv_Erfassung::seite();
				$this->fail( 'Eine Seitenantwort wurde erwartet.' );
			} catch ( RuntimeException $fehler ) {
				$this->assertSame( 403, $fehler->getCode() );
			}
			$this->assertSame( 'Die Erfassung ist für diese WordPress-Rolle nicht freigegeben.', $wp_die_meldung );
			$this->assertSame( 0, $anfragen );
		} finally {
			$_GET = $vorher;
			remove_filter( 'wp_die_handler', $handler );
			remove_filter( 'pre_http_request', $mock );
		}
	}

	public function test_erste_speicherung_verschluesselt_den_schluessel_einmal(): void {
		delete_option( Urinet_Archiv_Einstellungen::OPTION );
		Urinet_Archiv_Einstellungen::registrieren();
		$neu = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'             => 'https://example.invalid',
				'cache_minuten'   => '10',
				'lese_schluessel' => $this->token,
			)
		);
		update_option( Urinet_Archiv_Einstellungen::OPTION, $neu );
		$werte = Urinet_Archiv_Einstellungen::werte();
		$this->assertSame( $this->token, Urinet_Archiv_Einstellungen::entschluesseln( $werte['lese_schluessel'] ) );
		$this->assertArrayNotHasKey( Urinet_Archiv_Einstellungen::OPTION, get_registered_settings() );
	}

	// phpcs:disable WordPress.WP.AlternativeFunctions.file_system_operations_fopen,WordPress.WP.AlternativeFunctions.file_system_operations_fwrite,WordPress.WP.AlternativeFunctions.file_system_operations_fclose -- Simulierte Eingabeströme im Speicher.
	public function test_json_eingang_ohne_content_length_ist_begrenzt(): void {
		$strom = fopen( 'php://temp', 'w+' );
		$json  = '{"_wpnonce":"test","url":"https://example.invalid","cache_minuten":"10"}';
		fwrite( $strom, $json );
		rewind( $strom );
		$eingabe = Urinet_Archiv_Einstellungen::eingang_lesen( $strom, null, 'application/json' );
		$this->assertIsArray( $eingabe );
		$this->assertSame( '10', $eingabe['cache_minuten'] );
		fclose( $strom );

		$strom = fopen( 'php://temp', 'w+' );
		fwrite( $strom, str_repeat( 'x', Urinet_Archiv_Einstellungen::MAX_EINGANG + 100 ) );
		rewind( $strom );
		$fehler = Urinet_Archiv_Einstellungen::eingang_lesen( $strom, null, 'application/json' );
		$this->assertWPError( $fehler );
		$this->assertSame( 413, $fehler->get_error_data()['status'] );
		$this->assertSame( Urinet_Archiv_Einstellungen::MAX_EINGANG + 1, ftell( $strom ) );
		fclose( $strom );

		$prefix = '{"_wpnonce":"test","cache_minuten":"10","url":"';
		$suffix = '"}';
		$strom  = fopen( 'php://temp', 'w+' );
		fwrite( $strom, $prefix . str_repeat( 'x', Urinet_Archiv_Einstellungen::MAX_EINGANG - strlen( $prefix . $suffix ) ) . $suffix );
		rewind( $strom );
		$this->assertIsArray( Urinet_Archiv_Einstellungen::eingang_lesen( $strom, null, 'application/json' ) );
		fclose( $strom );
	}

	public function test_json_eingang_prueft_laenge_und_festes_schema(): void {
		foreach ( array(
			array( '{"_wpnonce":"test","url":"x","cache_minuten":"10","extra":"x"}', null, 'application/json', 400 ),
			array( '{"_wpnonce":"test","url":"x","cache_minuten":[]}', null, 'application/json', 400 ),
			array( '{}', '8193', 'application/json', 413 ),
			array( '{}', '2', 'application/x-www-form-urlencoded', 415 ),
			array( str_repeat( 'x', 8193 ), '1', 'application/json', 413 ),
		) as $fall ) {
			$strom = fopen( 'php://temp', 'w+' );
			fwrite( $strom, $fall[0] );
			rewind( $strom );
			$fehler = Urinet_Archiv_Einstellungen::eingang_lesen( $strom, $fall[1], $fall[2] );
			$this->assertWPError( $fehler );
			$this->assertSame( $fall[3], $fehler->get_error_data()['status'] );
			fclose( $strom );
		}
	}
	// phpcs:enable WordPress.WP.AlternativeFunctions.file_system_operations_fopen,WordPress.WP.AlternativeFunctions.file_system_operations_fwrite,WordPress.WP.AlternativeFunctions.file_system_operations_fclose

	public function test_erfassungsschluessel_und_geschaeftsstellenrolle(): void {
		$erfassung = 'synthetisch-erfassung-' . bin2hex( random_bytes( 8 ) );
		$neu       = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'                    => 'https://example.invalid',
				'cache_minuten'          => '10',
				'erfassung_schluessel'   => $erfassung,
				'rolle_geschaeftsstelle' => 'editor',
			)
		);
		$this->assertSame( $erfassung, Urinet_Archiv_Einstellungen::entschluesseln( $neu['erfassung_schluessel'] ) );
		$this->assertStringNotContainsString( $erfassung, $neu['erfassung_schluessel'] );
		$this->assertSame( 'editor', $neu['rolle_geschaeftsstelle'] );
		update_option( Urinet_Archiv_Einstellungen::OPTION, $neu );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'administrator' ) ) );
		ob_start();
		Urinet_Archiv_Einstellungen::seite();
		$html = ob_get_clean();
		$this->assertStringNotContainsString( $erfassung, $html );
		$this->assertStringNotContainsString( $neu['erfassung_schluessel'], $html );
		$this->assertStringContainsString( 'Bei Änderung der Archiv-URL werden beide gespeicherten Schlüssel verworfen.', $html );
		$this->assertStringContainsString( 'rolle_geschaeftsstelle', $html );
		$entfernt = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'                 => 'https://example.invalid',
				'cache_minuten'       => '10',
				'erfassung_entfernen' => '1',
			)
		);
		$this->assertSame( '', $entfernt['erfassung_schluessel'] );
		$this->assertSame( '', $entfernt['rolle_geschaeftsstelle'] );
	}

	public function test_geaenderte_archiv_url_verwirft_bisherige_schluessel_und_verlangt_neue(): void {
		$neuer_lese_schluessel = 'neu-lesen-' . bin2hex( random_bytes( 8 ) );
		$neu                   = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'             => 'https://neues-archiv.example.invalid',
				'cache_minuten'   => '10',
				'lese_schluessel' => $neuer_lese_schluessel,
			)
		);
		$this->assertSame( 'https://neues-archiv.example.invalid', $neu['url'] );
		$this->assertSame( $neuer_lese_schluessel, Urinet_Archiv_Einstellungen::entschluesseln( $neu['lese_schluessel'] ) );

		$alterfassung                = 'alt-erfassung-' . bin2hex( random_bytes( 8 ) );
		$alt                         = Urinet_Archiv_Einstellungen::werte();
		$alt['erfassung_schluessel'] = Urinet_Archiv_Einstellungen::verschluesseln( $alterfassung );
		update_option( Urinet_Archiv_Einstellungen::OPTION, $alt );
		$neu_ohne_erfassung = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'             => 'https://anderes-archiv.example.invalid',
				'cache_minuten'   => '10',
				'lese_schluessel' => $neuer_lese_schluessel,
			)
		);
		$this->assertSame( $alt, $neu_ohne_erfassung );
		$this->assertStringContainsString( 'neuen Erfassungs-Schlüssel', get_settings_errors( Urinet_Archiv_Einstellungen::OPTION )[0]['message'] );

		$neuer_erfassungsschluessel = 'neu-erfassung-' . bin2hex( random_bytes( 8 ) );
		$neu_mit_beiden             = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'                    => 'https://anderes-archiv.example.invalid',
				'cache_minuten'          => '10',
				'lese_schluessel'        => $neuer_lese_schluessel,
				'erfassung_schluessel'   => $neuer_erfassungsschluessel,
				'rolle_geschaeftsstelle' => 'editor',
			)
		);
		$this->assertSame( $neuer_lese_schluessel, Urinet_Archiv_Einstellungen::entschluesseln( $neu_mit_beiden['lese_schluessel'] ) );
		$this->assertSame( $neuer_erfassungsschluessel, Urinet_Archiv_Einstellungen::entschluesseln( $neu_mit_beiden['erfassung_schluessel'] ) );
		$this->assertSame( 'editor', $neu_mit_beiden['rolle_geschaeftsstelle'] );
	}

	public function test_geaenderte_archiv_url_ohne_neuen_leseschluessel_bleibt_unveraendert(): void {
		$GLOBALS['wp_settings_errors'] = array();
		$alt                           = Urinet_Archiv_Einstellungen::werte();
		$neu                           = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'           => 'https://anderes-archiv.example.invalid',
				'cache_minuten' => '10',
			)
		);
		$this->assertSame( $alt, $neu );
		$this->assertStringContainsString( 'neuen Lese-Schlüssel', get_settings_errors( Urinet_Archiv_Einstellungen::OPTION )[0]['message'] );
	}

	public function test_invalidierung_erhaelt_bisherige_einstellungen(): void {
		$alt = Urinet_Archiv_Einstellungen::werte();
		$neu = Urinet_Archiv_Einstellungen::validieren(
			array(
				'url'           => 'http://example.invalid',
				'cache_minuten' => '10',
			)
		);
		$this->assertSame( $alt, $neu );
		$this->assertNotEmpty( get_settings_errors( Urinet_Archiv_Einstellungen::OPTION ) );
	}

	public function test_cache_dauer_haelt_beide_grenzen_ein(): void {
		$alt = Urinet_Archiv_Einstellungen::werte();
		foreach ( array( array( '1', 1 ), array( '1440', 1440 ) ) as $fall ) {
			$GLOBALS['wp_settings_errors'] = array();
			$neu                           = Urinet_Archiv_Einstellungen::validieren(
				array(
					'url'           => 'https://example.invalid',
					'cache_minuten' => $fall[0],
				)
			);
			$this->assertSame( $fall[1], $neu['cache_minuten'] );
			$this->assertSame( array(), get_settings_errors( Urinet_Archiv_Einstellungen::OPTION ) );
		}
		foreach ( array( '0', '1441' ) as $ungueltig ) {
			$GLOBALS['wp_settings_errors'] = array();
			$neu                           = Urinet_Archiv_Einstellungen::validieren(
				array(
					'url'           => 'https://example.invalid',
					'cache_minuten' => $ungueltig,
				)
			);
			$this->assertSame( $alt, $neu );
			$this->assertNotEmpty( get_settings_errors( Urinet_Archiv_Einstellungen::OPTION ) );
		}
	}

	public function test_stufen_und_cache_sind_getrennt(): void {
		$aufrufe = array();
		update_option( Urinet_Archiv_Feed::LESE_OK, time() );
		// phpcs:ignore WordPress.WP.AlternativeFunctions.file_get_contents_file_get_contents -- Lokal erzeugte Testdaten.
		$fixtures = json_decode( file_get_contents( __DIR__ . '/vertrag.json' ), true, 512, JSON_THROW_ON_ERROR );
		$mock     = static function ( $preempt, $args ) use ( &$aufrufe, $fixtures ) {
			$aufrufe[] = $args['headers'];
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode( $fixtures['dokumente'] + array( 'unbekannt' => 'ignorieren' ) ),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		wp_set_current_user( 0 );
		$this->assertIsArray( Urinet_Archiv_Client::lesen( 'dokumente' ) );
		Urinet_Archiv_Client::lesen( 'dokumente' );
		$mitglied = self::factory()->user->create( array( 'role' => 'subscriber' ) );
		wp_set_current_user( $mitglied );
		$this->assertSame( 'mitglieder', Urinet_Archiv_Einstellungen::stufe() );
		Urinet_Archiv_Client::lesen( 'dokumente' );
		Urinet_Archiv_Client::lesen( 'dokumente' );
		$user = wp_get_current_user();
		$user->add_role( 'editor' );
		$this->assertSame( 'vorstand', Urinet_Archiv_Einstellungen::stufe() );
		Urinet_Archiv_Client::lesen( 'dokumente' );
		Urinet_Archiv_Client::lesen( 'dokumente' );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertCount( 5, $aufrufe );
		$this->assertSame( array( 'oeffentlich', 'mitglieder', 'mitglieder', 'vorstand', 'vorstand' ), array_column( $aufrufe, 'X-Archiv-Zugriff' ) );
		$this->assertSame( 'Bearer ' . $this->token, $aufrufe[0]['Authorization'] );
	}

	public function test_details_cache_gilt_nur_fuer_oeffentliche_stufe(): void {
		$id      = '11111111-2222-4333-8444-555555555555';
		$aufrufe = 0;
		update_option( Urinet_Archiv_Feed::LESE_OK, time() );
		$mock = static function ( $preempt, $args, $url ) use ( &$aufrufe ) {
			if ( str_ends_with( $url, '/public/v1/dokumente/11111111-2222-4333-8444-555555555555' ) ) {
				++$aufrufe;
				return array(
					'response' => array( 'code' => 200 ),
					'body'     => '{"titel":"Öffentlicher Titel"}',
					'headers'  => array(),
				);
			}
			return $preempt;
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$this->assertSame( 'Öffentlicher Titel', Urinet_Archiv_Client::details( $id )['titel'] );
			$this->assertSame( 'Öffentlicher Titel', Urinet_Archiv_Client::details( $id )['titel'] );
			$this->assertSame( 1, $aufrufe );

			$mitglied = self::factory()->user->create( array( 'role' => 'subscriber' ) );
			wp_set_current_user( $mitglied );
			Urinet_Archiv_Client::details( $id );
			Urinet_Archiv_Client::details( $id );
			$this->assertSame( 3, $aufrufe );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
	}

	public function test_suche_cache_trennt_parameter_und_schluessel(): void {
		$aufrufe = array();
		update_option( Urinet_Archiv_Feed::LESE_OK, time() );
		$mock = static function ( $preempt, $args, $url ) use ( &$aufrufe ) {
			parse_str( (string) wp_parse_url( $url, PHP_URL_QUERY ), $parameter );
			$aufrufe[] = $parameter;
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode(
					array(
						'treffer'    => array( $parameter['q'] ?? '' ),
						'degradiert' => false,
					)
				),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$erste = Urinet_Archiv_Client::lesen(
				'suche',
				array(
					'q'    => 'erstes',
					'jahr' => '2026',
				)
			);
			$this->assertSame( 'erstes', $erste['treffer'][0] );
			$gleich = Urinet_Archiv_Client::lesen(
				'suche',
				array(
					'jahr' => '2026',
					'q'    => 'erstes',
				)
			);
			$this->assertSame( 'erstes', $gleich['treffer'][0] );
			$andere = Urinet_Archiv_Client::lesen(
				'suche',
				array(
					'q'    => 'zweites',
					'jahr' => '2026',
				)
			);
			$this->assertSame( 'zweites', $andere['treffer'][0] );

			$werte                    = Urinet_Archiv_Einstellungen::werte();
			$werte['lese_schluessel'] = Urinet_Archiv_Einstellungen::verschluesseln( 'synthetisch-neuer-leseschluessel' );
			update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
			$neuer_schluessel = Urinet_Archiv_Client::lesen(
				'suche',
				array(
					'q'    => 'erstes',
					'jahr' => '2026',
				)
			);
			$this->assertSame( 'erstes', $neuer_schluessel['treffer'][0] );
			$this->assertCount( 3, $aufrufe );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
	}

	public function test_oeffentlicher_suchcache_verwendet_eingestellte_cache_dauer(): void {
		global $wpdb;

		$werte                  = Urinet_Archiv_Einstellungen::werte();
		$werte['cache_minuten'] = 7;
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		update_option( Urinet_Archiv_Feed::LESE_OK, time() );
		$mock = static fn() => array(
			'response' => array( 'code' => 200 ),
			'body'     => '{"treffer":[],"degradiert":false}',
			'headers'  => array(),
		);
		add_filter( 'pre_http_request', $mock );
		try {
			$this->assertIsArray( Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch-cache-ttl' ) ) );
		} finally {
			remove_filter( 'pre_http_request', $mock );
		}
		// phpcs:ignore WordPress.DB.DirectDatabaseQuery
		$ablauf = $wpdb->get_var( $wpdb->prepare( "SELECT option_value FROM {$wpdb->options} WHERE option_name LIKE %s ORDER BY option_id DESC LIMIT 1", '_transient_timeout_ua_%' ) );
		$this->assertIsNumeric( $ablauf );
		$this->assertGreaterThanOrEqual( time() + 419, (int) $ablauf );
		$this->assertLessThanOrEqual( time() + 421, (int) $ablauf );
	}

	public function test_lesewege_teilen_besucher_slots_und_downloads_haben_eigene(): void {
		$client_hash = new ReflectionMethod( Urinet_Archiv_Client::class, 'client_hash' );
		$client_hash->setAccessible( true );
		$hatte_peer             = array_key_exists( 'REMOTE_ADDR', $_SERVER );
		$peer                   = isset( $_SERVER['REMOTE_ADDR'] ) && is_string( $_SERVER['REMOTE_ADDR'] )
			? sanitize_text_field( wp_unslash( $_SERVER['REMOTE_ADDR'] ) ) // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized -- Controlled synthetic test address.
			: null;
		$_SERVER['REMOTE_ADDR'] = '192.0.2.20';
		$client                 = $client_hash->invoke( null );
		$belegen                = new ReflectionMethod( Urinet_Archiv_Client::class, 'request_slot_belegen' );
		$belegen->setAccessible( true );
		$slots        = array();
		$anderer_slot = null;
		$aufrufe      = 0;
		$mock         = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return new WP_Error( 'unerwartet', 'Keine externe Anfrage erwartet.' );
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$slots[]                = $belegen->invoke( null, $client, 'lesen' );
			$slots[]                = $belegen->invoke( null, $client, 'lesen' );
			$_SERVER['REMOTE_ADDR'] = '192.0.2.21';
			$anderer_slot           = $belegen->invoke( null, $client_hash->invoke( null ), 'lesen' );
			$this->assertNotNull( $anderer_slot );
			$_SERVER['REMOTE_ADDR'] = '192.0.2.20';
			$this->assertWPError( Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch' ) ) );
			$this->assertSame( 429, Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch' ) )->get_error_data()['status'] );
			$this->assertSame( 429, Urinet_Archiv_Client::details( '11111111-2222-4333-8444-555555555555' )->get_error_data()['status'] );
			$this->assertSame( 0, $aufrufe );

			// Belegte Download-Plätze (hier: nicht freigegeben) sperren nur weitere Downloads.
			$_SERVER['REMOTE_ADDR'] = '192.0.2.22';
			$client                 = $client_hash->invoke( null );
			$slots[]                = $belegen->invoke( null, $client, 'datei' );
			$slots[]                = $belegen->invoke( null, $client, 'datei' );
			$this->assertNotNull( $slots[3] );
			$this->assertNull( $belegen->invoke( null, $client, 'datei' ) );
			foreach ( array( 'suche', 'dokumente' ) as $pfad ) {
				$antwort = Urinet_Archiv_Client::lesen( $pfad );
				$this->assertWPError( $antwort );
				$this->assertNotSame( 'archiv_beschaeftigt', $antwort->get_error_code() );
			}
			$this->assertSame( 2, $aufrufe );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
			$freigeben = new ReflectionMethod( Urinet_Archiv_Client::class, 'request_slot_freigeben' );
			$freigeben->setAccessible( true );
			foreach ( $slots as $slot ) {
				if ( null !== $slot ) {
					$freigeben->invoke( null, $slot );
				}
			}
			if ( null !== $anderer_slot ) {
				$freigeben->invoke( null, $anderer_slot );
			}
			if ( $hatte_peer ) {
				$_SERVER['REMOTE_ADDR'] = $peer;
			} else {
				unset( $_SERVER['REMOTE_ADDR'] );
			}
		}
	}

	public function test_suchgrenze_je_besucher_gilt_im_zeitfenster(): void {
		global $wpdb;

		// Nicht über eine Minutengrenze hinweg prüfen.
		$rest = 60 - time() % 60;
		if ( $rest < 10 ) {
			sleep( $rest );
		}
		$aufrufe = 0;
		$mock    = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => '{"treffer":[],"degradiert":false}',
				'headers'  => array(),
			);
		};
		$grenzen = static fn() => array(
			'suche' => 3,
			'lesen' => 'ungültig',
		);
		$zaehler = static fn() => $wpdb->get_col( "SELECT option_name FROM {$wpdb->options} WHERE option_name LIKE 'ua\\_rate\\_%'" ); // phpcs:ignore WordPress.DB.DirectDatabaseQuery
		$ip      = $_SERVER['REMOTE_ADDR'] ?? null; // phpcs:ignore WordPress.Security.ValidatedSanitizedInput -- Controlled synthetic test address.
		add_filter( 'pre_http_request', $mock, 10, 3 );
		add_filter( 'urinet_archiv_rategrenzen', $grenzen );
		try {
			$_SERVER['REMOTE_ADDR'] = '192.0.2.30';
			for ( $i = 1; $i <= 3; ++$i ) {
				$this->assertIsArray( Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch ' . $i ) ) );
			}
			$abgelehnt = Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch 4' ) );
			$this->assertWPError( $abgelehnt );
			$this->assertSame( 429, $abgelehnt->get_error_data()['status'] );
			$this->assertSame( 3, $aufrufe );

			$namen = $zaehler();
			$this->assertCount( 1, $namen );
			$this->assertMatchesRegularExpression( '/^ua_rate_\d+_suche_[a-f0-9]{64}$/', $namen[0] );
			$this->assertSame( array(), $wpdb->get_col( "SELECT option_name FROM {$wpdb->options} WHERE option_name LIKE 'ua\\_request\\_%'" ) ); // phpcs:ignore WordPress.DB.DirectDatabaseQuery

			// Ein anderer Besucher ist nicht betroffen.
			$_SERVER['REMOTE_ADDR'] = '192.0.2.31';
			$this->assertIsArray( Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch 5' ) ) );
			$this->assertSame( 4, $aufrufe );

			// Fenster ablaufen lassen: Die Zähler gehören nun zur vorletzten Minute.
			$jetzt = intdiv( time(), 60 );
			// phpcs:ignore WordPress.DB.DirectDatabaseQuery
			$wpdb->query( $wpdb->prepare( "UPDATE {$wpdb->options} SET option_name = REPLACE(option_name, %s, %s) WHERE option_name LIKE %s", 'ua_rate_' . $jetzt, 'ua_rate_' . ( $jetzt - 2 ), 'ua\\_rate\\_%' ) );
			$_SERVER['REMOTE_ADDR'] = '192.0.2.30';
			$this->assertIsArray( Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'synthetisch 6' ) ) );
			$this->assertSame( 5, $aufrufe );
			$namen = $zaehler();
			$this->assertCount( 1, $namen, 'Abgelaufene Zähler werden entfernt.' );
			$this->assertStringNotContainsString( 'ua_rate_' . ( $jetzt - 2 ) . '_', $namen[0] );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
			remove_filter( 'urinet_archiv_rategrenzen', $grenzen );
			if ( null === $ip ) {
				unset( $_SERVER['REMOTE_ADDR'] );
			} else {
				$_SERVER['REMOTE_ADDR'] = $ip;
			}
		}
	}

	public function test_lesegrenze_gilt_fuer_alle_lesewege_und_ist_von_der_suche_getrennt(): void {
		$zaehlen = new ReflectionMethod( Urinet_Archiv_Client::class, 'rate_zaehlen' );
		$zaehlen->setAccessible( true );
		$client = str_repeat( 'b', 64 );
		$jetzt  = 1800000000;
		for ( $i = 0; $i < 60; ++$i ) {
			$this->assertTrue( $zaehlen->invoke( null, $client, 'lesen', $jetzt + $i ) );
		}
		$this->assertFalse( $zaehlen->invoke( null, $client, 'lesen', $jetzt + 59 ) );
		for ( $i = 0; $i < 6; ++$i ) {
			$this->assertTrue( $zaehlen->invoke( null, $client, 'suche', $jetzt ) );
		}
		$this->assertFalse( $zaehlen->invoke( null, $client, 'suche', $jetzt ) );
		$this->assertTrue( $zaehlen->invoke( null, $client, 'suche', $jetzt + 60 ) );

		$rest = 60 - time() % 60;
		if ( $rest < 10 ) {
			sleep( $rest );
		}
		$aufrufe = 0;
		$mock    = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return new WP_Error( 'test', 'Synthetischer Ausfall' );
		};
		$grenzen = static fn() => array( 'lesen' => 1 );
		add_filter( 'pre_http_request', $mock, 10, 3 );
		add_filter( 'urinet_archiv_rategrenzen', $grenzen );
		try {
			$this->assertWPError( Urinet_Archiv_Client::umleitung( 'https://example.invalid/alt' ) );
			$this->assertSame( 1, $aufrufe );
			$id = '11111111-2222-4333-8444-555555555555';
			$this->assertSame( 429, Urinet_Archiv_Client::umleitung( 'https://example.invalid/alt' )->get_error_data()['status'] );
			$this->assertSame( 429, Urinet_Archiv_Client::details( $id )->get_error_data()['status'] );
			$this->assertSame( 429, Urinet_Archiv_Client::lesen( 'dokumente' )->get_error_data()['status'] );
			ob_start();
			@Urinet_Archiv_Client::ausliefern( $id ); // phpcs:ignore WordPress.PHP.NoSilencedErrors.Discouraged -- PHPUnit hat die Header bereits gesendet.
			$this->assertStringContainsString( 'Zu viele Anfragen', ob_get_clean() );
			$this->assertSame( 1, $aufrufe );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
			remove_filter( 'urinet_archiv_rategrenzen', $grenzen );
		}
	}

	/**
	 * DONOTCACHEPAGE gilt prozessweit und darf andere Tests nicht beeinflussen.
	 *
	 * @runInSeparateProcess
	 * @preserveGlobalState disabled
	 */
	public function test_erhoehte_stufe_verhindert_die_ablage_im_seiten_cache(): void {
		$this->assertFalse( defined( 'DONOTCACHEPAGE' ) );
		wp_set_current_user( 0 );
		Urinet_Archiv_Frontend::suche();
		$this->assertFalse( defined( 'DONOTCACHEPAGE' ) );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'subscriber' ) ) );
		Urinet_Archiv_Frontend::suche();
		$this->assertTrue( defined( 'DONOTCACHEPAGE' ) && DONOTCACHEPAGE );
	}

	/**
	 * DONOTCACHEPAGE gilt prozessweit und darf andere Tests nicht beeinflussen.
	 *
	 * @runInSeparateProcess
	 * @preserveGlobalState disabled
	 */
	public function test_erhoehte_stufe_verhindert_auch_die_ablage_der_liste(): void {
		$mock = static fn() => new WP_Error( 'test', 'Synthetischer Ausfall' );
		add_filter( 'pre_http_request', $mock );
		wp_set_current_user( 0 );
		Urinet_Archiv_Frontend::liste();
		$this->assertFalse( defined( 'DONOTCACHEPAGE' ) );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'subscriber' ) ) );
		Urinet_Archiv_Frontend::liste();
		$this->assertTrue( defined( 'DONOTCACHEPAGE' ) && DONOTCACHEPAGE );
	}

	/**
	 * Der Statuscode lässt sich nur setzen, solange noch keine Header gesendet sind.
	 *
	 * @runInSeparateProcess
	 * @preserveGlobalState disabled
	 */
	public function test_erreichte_grenze_antwortet_dem_besucher_mit_429(): void {
		$this->assertFalse( headers_sent() );
		$status = array();
		$merken = static function ( $kopf, $code ) use ( &$status ) {
			$status[] = $code;
			return $kopf;
		};
		// Hält die Dokumentseite vor ihrem exit an.
		$anhalten = static function ( $kopf, $code ) {
			throw new RuntimeException( 'Status ' . (int) $code );
		};
		$mock     = static fn() => new WP_Error( 'test', 'Synthetischer Ausfall' );
		$zaehlen  = static fn( $sql ) => str_starts_with( $sql, 'INSERT INTO' ) && str_contains( $sql, 'ua_rate_' ) ? 'SELECT 1 WHERE 1 = 0' : $sql;
		add_filter( 'pre_http_request', $mock );
		add_filter( 'query', $zaehlen );
		add_filter( 'status_header', $merken, 10, 2 );
		$_GET['urinet_archiv_q'] = 'synthetisch';
		$this->assertStringContainsString( 'viele Anfragen', Urinet_Archiv_Frontend::suche() );
		$this->assertSame( array( 429 ), $status );

		remove_filter( 'status_header', $merken, 10 );
		add_filter( 'status_header', $anhalten, 10, 2 );
		$_SERVER['REQUEST_METHOD'] = 'GET';
		set_query_var( 'urinet_archiv_dokument', '11111111-2222-4333-8444-555555555555' );
		$this->expectExceptionMessage( 'Status 429' );
		Urinet_Archiv_Frontend::route();
	}

	public function test_oeffentliche_routen_nehmen_nur_uuids_an(): void {
		global $wp_rewrite;

		Urinet_Archiv_Frontend::rewrite();
		$treffer = static function ( string $pfad ) use ( $wp_rewrite ): bool {
			foreach ( $wp_rewrite->extra_rules_top as $muster => $ziel ) {
				if ( str_contains( $ziel, 'urinet_archiv_' ) && preg_match( '#' . $muster . '#', $pfad ) ) {
					return true;
				}
			}
			return false;
		};
		foreach ( array( 'urinet-archiv/dokument/', 'urinet-archiv-datei/' ) as $route ) {
			$this->assertTrue( $treffer( $route . '11111111-2222-4333-8444-555555555555' ) );
			foreach ( array( '..', 'filter', '11111111-2222-4333-8444-55555555555' ) as $id ) {
				$this->assertFalse( $treffer( $route . $id ), $route . $id );
			}
		}
	}

	/** Der ganze Download-Ablauf in einem eigenen Prozess; cURL und header() sind dort durch Attrappen ersetzt. */
	public function test_download_ablauf_prueft_weiterleitung_und_kopfzeilen(): void {
		if ( ! function_exists( 'shell_exec' ) || ! defined( 'PHP_BINARY' ) || '' === PHP_BINARY ) {
			$this->markTestSkipped( 'shell_exec() und PHP_BINARY werden für den isolierten PHP-Prozess benötigt.' );
		}

		$skript = <<<'PHP'
define( 'ABSPATH', '/' );
define( 'MINUTE_IN_SECONDS', 60 );
define( 'URINET_ARCHIV_DOWNLOAD_ERLAUBTE_HOSTS', array( 'files.example.invalid' ) );
$GLOBALS['protokoll'] = array();
final class Urinet_Archiv_Einstellungen {
	public static function werte() {
		return array( 'url' => 'https://example.invalid', 'lese_schluessel' => 'synthetisch', 'erfassung_schluessel' => '' );
	}
	public static function stufe() {
		return 'oeffentlich';
	}
	public static function entschluesseln( $wert ) {
		return $wert;
	}
}
function add_option() {
	return true;
}
function wp_generate_uuid4() {
	return 'synthetisch';
}
function maybe_serialize( $wert ) {
	return serialize( $wert );
}
function wp_cache_delete() {}
function wp_salt() {
	return 'synthetisch';
}
function apply_filters( $name, $wert ) {
	return $wert;
}
function is_wp_error() {
	return false;
}
function wp_parse_url( $url ) {
	return parse_url( $url );
}
function esc_url_raw( $url ) {
	return $url;
}
function nocache_headers() {
	$GLOBALS['protokoll'][] = 'no-cache';
}
function status_header( $status ) {
	$GLOBALS['protokoll'][] = $status;
}
function wp_redirect( $ziel, $status ) {
	$GLOBALS['protokoll'][] = $status . ' ' . $ziel;
}
function header( $zeile ) {
	$GLOBALS['protokoll'][] = $zeile;
}
function curl_init( $url ) {
	$GLOBALS['protokoll'][] = 'Abruf';
	return $url;
}
function curl_setopt_array( $curl, $optionen ) {
	$GLOBALS['optionen'] = $optionen;
}
function curl_exec( $curl ) {
	foreach ( array( 'HTTP/1.1 ' . $GLOBALS['argv'][3], 'Content-Type: ' . $GLOBALS['argv'][4] ) as $zeile ) {
		$GLOBALS['optionen'][ CURLOPT_HEADERFUNCTION ]( $curl, $zeile );
	}
	return strlen( $GLOBALS['argv'][5] ) === $GLOBALS['optionen'][ CURLOPT_WRITEFUNCTION ]( $curl, $GLOBALS['argv'][5] );
}
function curl_getinfo() {
	return (int) $GLOBALS['argv'][3];
}
function curl_error() {
	return '';
}
$GLOBALS['wpdb'] = new class() {
	public $options = 'options';
	public function prepare( $sql ) {
		return $sql;
	}
	public function esc_like( $text ) {
		return $text;
	}
	public function query() {
		return 1;
	}
	public function delete() {
		return 1;
	}
};
require $argv[1];
ob_start();
Urinet_Archiv_Client::ausliefern( $argv[2] );
$ausgabe = ob_get_clean();
echo json_encode( array( 'protokoll' => $GLOBALS['protokoll'], 'ausgabe' => $ausgabe ) );
PHP;
		$abruf  = static function ( string $id, string $status, string $typ, string $inhalt ) use ( $skript ): array {
			$gesperrt = 'header,curl_init,curl_setopt_array,curl_exec,curl_getinfo,curl_error';
			$befehl   = array( PHP_BINARY, '-d', 'disable_functions=' . $gesperrt, '-r', $skript, '--', dirname( __DIR__ ) . '/includes/class-client.php', $id, $status, $typ, $inhalt );
			$ausgabe  = shell_exec( implode( ' ', array_map( 'escapeshellarg', $befehl ) ) . ' 2>&1' ); // phpcs:ignore WordPress.PHP.DiscouragedPHPFunctions -- Fester Testbefehl.
			$ergebnis = json_decode( (string) $ausgabe, true );
			self::assertIsArray( $ergebnis, (string) $ausgabe );
			return $ergebnis;
		};
		$id     = '11111111-2222-4333-8444-555555555555';
		$json   = static fn( string $url ): string => wp_json_encode( array( 'url' => $url ) );

		$erlaubt = $abruf( $id, '200', 'application/json', $json( 'https://files.example.invalid/probe' ) );
		$this->assertContains( '302 https://files.example.invalid/probe', $erlaubt['protokoll'] );
		foreach ( array( 'https://fremd.example.invalid/probe', 'http://files.example.invalid/probe' ) as $ziel ) {
			$fremd = $abruf( $id, '200', 'application/json', $json( $ziel ) );
			$this->assertSame( array( 'no-cache', 'X-Content-Type-Options: nosniff', 'Abruf', 404 ), $fremd['protokoll'] );
			$this->assertSame( '', $fremd['ausgabe'] );
		}

		$datei = $abruf( $id, '200', 'text/html', 'synthetischer Inhalt' );
		$this->assertSame( 'synthetischer Inhalt', $datei['ausgabe'] );
		foreach ( array( 'Content-Type: application/octet-stream', 'Content-Disposition: attachment', 'X-Content-Type-Options: nosniff' ) as $kopf ) {
			$this->assertContains( $kopf, $datei['protokoll'] );
		}
		$this->assertNotContains( 'Content-Type: text/html', $datei['protokoll'] );

		$fehler = $abruf( $id, '500', 'text/html', 'synthetischer Fehler' );
		$this->assertContains( 404, $fehler['protokoll'] );
		$this->assertSame( '', $fehler['ausgabe'] );

		$this->assertSame( array( 'no-cache', 404 ), $abruf( '..', '200', 'application/pdf', 'x' )['protokoll'] );
	}

	public function test_platz_wird_beim_skriptende_freigegeben(): void {
		if ( ! function_exists( 'shell_exec' ) || ! defined( 'PHP_BINARY' ) || '' === PHP_BINARY ) {
			$this->markTestSkipped( 'Skriptende-Test übersprungen: shell_exec() und PHP_BINARY werden für den isolierten PHP-Prozess benötigt.' );
		}

		// Eigener PHP-Prozess: Das Skript endet mit exit, ohne dass jemand den Platz freigibt.
		$skript  = <<<'PHP'
define( 'ABSPATH', '/' );
define( 'MINUTE_IN_SECONDS', 60 );
$GLOBALS['zeilen'] = array();
function add_option( $name, $wert ) {
	if ( isset( $GLOBALS['zeilen'][ $name ] ) ) {
		return false;
	}
	$GLOBALS['zeilen'][ $name ] = serialize( $wert );
	return true;
}
function wp_generate_uuid4() {
	return bin2hex( random_bytes( 16 ) );
}
function maybe_serialize( $wert ) {
	return serialize( $wert );
}
function wp_cache_delete() {}
function wp_salt() {
	return 'synthetisch';
}
function apply_filters( $name, $wert ) {
	return $wert;
}
$GLOBALS['wpdb'] = new class() {
	public $options = 'options';
	public function prepare( $sql ) {
		return $sql;
	}
	public function esc_like( $text ) {
		return $text;
	}
	public function query() {
		return 1;
	}
	public function delete( $tabelle, $wo ) {
		if ( ( $GLOBALS['zeilen'][ $wo['option_name'] ] ?? null ) !== $wo['option_value'] ) {
			return 0;
		}
		unset( $GLOBALS['zeilen'][ $wo['option_name'] ] );
		return 1;
	}
};
require $argv[1];
$zulassen = new ReflectionMethod( 'Urinet_Archiv_Client', 'anfrage_zulassen' );
$zulassen->setAccessible( true );
$zulassen->invoke( null, 'lesen', 'datei' );
$fremd = $zulassen->invoke( null, 'lesen' );
$GLOBALS['zeilen'][ $fremd['name'] ] = 'fremde Lease';
echo 'belegt ' . count( $GLOBALS['zeilen'] );
register_shutdown_function( static function () {
	echo ', danach ' . implode( ',', $GLOBALS['zeilen'] );
} );
exit;
PHP;
		$befehl  = array( PHP_BINARY, '-r', $skript, '--', dirname( __DIR__ ) . '/includes/class-client.php' );
		$ausgabe = shell_exec( implode( ' ', array_map( 'escapeshellarg', $befehl ) ) . ' 2>&1' ); // phpcs:ignore WordPress.PHP.DiscouragedPHPFunctions -- Fester Testbefehl.
		$this->assertSame( 'belegt 2, danach fremde Lease', $ausgabe );
	}

	public function test_multisite_deinstallation_entfernt_zaehler_auf_allen_sites_und_belaesst_einstellungen(): void {
		if ( ! function_exists( 'shell_exec' ) || ! defined( 'PHP_BINARY' ) || '' === PHP_BINARY ) {
			$this->markTestSkipped( 'Multisite-Uninstall-Test übersprungen: shell_exec() und PHP_BINARY werden für den isolierten PHP-Prozess benötigt.' );
		}

		$skript  = <<<'PHP'
define( 'WP_UNINSTALL_PLUGIN', 'urinet-archiv-plugin/urinet-archiv.php' );
$GLOBALS['optionen'] = array(
	'options_1' => array( 'ua_rate_1' => 'x', 'ua_request_1' => 'x', 'ua_download_1' => 'x', 'urinet_archiv_einstellungen' => 'behalten' ),
	'options_2' => array( 'ua_rate_2' => 'x', 'ua_request_2' => 'x', 'ua_download_2' => 'x', 'urinet_archiv_einstellungen' => 'behalten' ),
);
function is_multisite() {
	return true;
}
function get_sites( $argumente ) {
	if ( 'ids' !== ( $argumente['fields'] ?? null ) || 0 !== ( $argumente['number'] ?? null ) ) {
		throw new RuntimeException( 'Alle Site-IDs müssen abgefragt werden.' );
	}
	return array( 1, 2 );
}
function switch_to_blog( $site_id ) {
	$GLOBALS['wpdb']->options = 'options_' . $site_id;
	return true;
}
function restore_current_blog() {
	$GLOBALS['wpdb']->options = 'options_1';
	return true;
}
$GLOBALS['wpdb'] = new class() {
	public $options = 'options_1';
	private $praefix;
	public function esc_like( $text ) {
		return $text;
	}
	public function prepare( $sql, ...$argumente ) {
		$this->praefix = $argumente[1];
		return $sql;
	}
	public function query( $sql ) {
		$entfernt = 0;
		$praefix  = rtrim( $this->praefix, '%' );
		foreach ( $GLOBALS['optionen'][ $this->options ] as $name => $wert ) {
			if ( str_starts_with( $name, $praefix ) ) {
				unset( $GLOBALS['optionen'][ $this->options ][ $name ] );
				++$entfernt;
			}
		}
		return $entfernt;
	}
};
require $argv[1];
echo json_encode( $GLOBALS['optionen'] );
PHP;
		$befehl  = array( PHP_BINARY, '-r', $skript, '--', dirname( __DIR__ ) . '/uninstall.php' );
		$ausgabe = shell_exec( implode( ' ', array_map( 'escapeshellarg', $befehl ) ) . ' 2>&1' ); // phpcs:ignore WordPress.PHP.DiscouragedPHPFunctions -- Fester Testbefehl.
		$this->assertSame(
			'{"options_1":{"urinet_archiv_einstellungen":"behalten"},"options_2":{"urinet_archiv_einstellungen":"behalten"}}',
			$ausgabe
		);
	}

	public function test_datenbankfehler_beim_zaehlen_lehnt_die_anfrage_ab(): void {
		global $wpdb;

		$zaehlen = new ReflectionMethod( Urinet_Archiv_Client::class, 'rate_zaehlen' );
		$zaehlen->setAccessible( true );
		$versuche = 0;
		$defekt   = static function ( $sql ) use ( &$versuche ) {
			if ( str_starts_with( $sql, 'INSERT INTO' ) && str_contains( $sql, 'ua_rate_' ) ) {
				++$versuche;
				return 'SYNTHETISCH UNGUELTIG';
			}
			return $sql;
		};
		$aufrufe  = 0;
		$mock     = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return new WP_Error( 'unerwartet', 'Keine externe Anfrage erwartet.' );
		};
		$fehler   = $wpdb->suppress_errors( true );
		add_filter( 'query', $defekt );
		add_filter( 'pre_http_request', $mock );
		try {
			$this->assertFalse( $zaehlen->invoke( null, str_repeat( 'd', 64 ), 'suche', time() ) );
			$this->assertSame( 2, $versuche, 'Genau eine Wiederholung.' );
			$this->assertSame( 429, Urinet_Archiv_Client::lesen( 'suche' )->get_error_data()['status'] );
			$this->assertSame( 0, $aufrufe );
		} finally {
			remove_filter( 'query', $defekt );
			remove_filter( 'pre_http_request', $mock );
			$wpdb->suppress_errors( $fehler );
		}
	}

	public function test_download_verwendet_nur_https(): void {
		$optionen = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_curl_optionen' );
		$optionen->setAccessible( true );
		$stream = array();
		$werte  = $optionen->invokeArgs( null, array( 'synthetisch', &$stream ) );
		$this->assertSame( CURLPROTO_HTTPS, $werte[ CURLOPT_PROTOCOLS ] );
		$this->assertSame( CURLPROTO_HTTPS, $werte[ CURLOPT_REDIR_PROTOCOLS ] );
		$this->assertFalse( $werte[ CURLOPT_FOLLOWLOCATION ] );
	}

	/**
	 * Die WordPress-Konstante darf andere Tests nicht beeinflussen.
	 *
	 * @runInSeparateProcess
	 * @preserveGlobalState disabled
	 */
	public function test_deinstallation_entfernt_zaehler_und_sperren(): void {
		global $wpdb;

		foreach ( array( 'ua_rate_1_suche_x', 'ua_request_x_1', 'ua_request_lesen_x_1', 'ua_request_datei_x_1', 'ua_download_x_1', 'uaxrate_bleibt' ) as $name ) {
			add_option( $name, 'synthetisch', '', false );
		}
		if ( ! defined( 'WP_UNINSTALL_PLUGIN' ) ) {
			define( 'WP_UNINSTALL_PLUGIN', 'urinet-archiv-plugin/urinet-archiv.php' ); // phpcs:ignore WordPress.NamingConventions.PrefixAllGlobals.NonPrefixedConstantFound -- WordPress-Konstante.
		}
		require dirname( __DIR__ ) . '/uninstall.php';
		// phpcs:ignore WordPress.DB.DirectDatabaseQuery
		$this->assertSame( array( 'uaxrate_bleibt' ), $wpdb->get_col( "SELECT option_name FROM {$wpdb->options} WHERE option_value = 'synthetisch'" ) );
		$this->assertNotSame( '', Urinet_Archiv_Einstellungen::werte()['lese_schluessel'] );
	}

	public function test_dokument_ids_und_download_abruf_sind_strikt(): void {
		$this->assertTrue( Urinet_Archiv_Client::dokument_id_gueltig( '11111111-2222-4333-8444-555555555555' ) );
		foreach ( array( '111111112222-4333-8444-555555555555', '11111111-2222-3333-4444-55555555555', '../11111111-2222-4333-8444-555555555555' ) as $id ) {
			$this->assertFalse( Urinet_Archiv_Client::dokument_id_gueltig( $id ) );
			$details = Urinet_Archiv_Client::details( $id );
			$this->assertWPError( $details );
			$this->assertSame( 'anfrage_ungueltig', $details->get_error_code() );
		}

		$aufrufe = 0;
		$mock    = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return new WP_Error( 'unerwartet', 'Keine externe Anfrage erwartet.' );
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			ob_start();
			Urinet_Archiv_Client::ausliefern( '../11111111-2222-4333-8444-555555555555' );
			ob_end_clean();
			$this->assertSame( 0, $aufrufe );

			$get_request = new ReflectionMethod( Urinet_Archiv_Frontend::class, 'get_request' );
			$get_request->setAccessible( true );
			$hatte_methode             = array_key_exists( 'REQUEST_METHOD', $_SERVER );
			$methode                   = isset( $_SERVER['REQUEST_METHOD'] ) && is_string( $_SERVER['REQUEST_METHOD'] )
				? sanitize_text_field( wp_unslash( $_SERVER['REQUEST_METHOD'] ) ) // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized -- Controlled synthetic test method.
				: null;
			$_SERVER['REQUEST_METHOD'] = 'POST';
			$this->assertFalse( $get_request->invoke( null ) );
			$_SERVER['REQUEST_METHOD'] = 'GET';
			$this->assertTrue( $get_request->invoke( null ) );
			if ( $hatte_methode ) {
				$_SERVER['REQUEST_METHOD'] = $methode;
			} else {
				unset( $_SERVER['REQUEST_METHOD'] );
			}
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
	}

	public function test_download_url_und_fehlantworten_sind_abgesichert(): void {
		$url_gueltig = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_url_gueltig' );
		$url_gueltig->setAccessible( true );
		$this->assertTrue( $url_gueltig->invoke( null, 'https://files.example.invalid/dokument?token=synthetisch' ) );
		$basis_url = 'https://files.example.invalid/';
		$url_8192  = $basis_url . str_repeat( 'x', 8192 - strlen( $basis_url ) );
		$url_8193  = $basis_url . str_repeat( 'x', 8193 - strlen( $basis_url ) );
		$this->assertTrue( $url_gueltig->invoke( null, $url_8192 ) );
		$this->assertFalse( $url_gueltig->invoke( null, $url_8193 ) );
		foreach ( array(
			'http://files.example.invalid/dokument',
			'https://user:pass@files.example.invalid/dokument',
			'https://files.example.invalid/dokument#fragment',
			'javascript:alert(1)',
			'https://files.example.invalid/' . str_repeat( 'x', 8193 ),
		) as $url ) {
			$this->assertFalse( $url_gueltig->invoke( null, $url ) );
		}

		$stream        = array(
			'inhalt' => '',
			'laenge' => '',
			'start'  => false,
			'typ'    => 'application/json',
			'status' => 429,
		);
		$write_methode = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_write_callback' );
		$write_methode->setAccessible( true );
		$argumente = array( &$stream );
		$write     = $write_methode->invokeArgs( null, $argumente );
		ob_start();
		try {
			$this->assertSame( 700000, $write( null, str_repeat( 'x', 700000 ) ) );
			$this->assertSame( 0, $write( null, str_repeat( 'y', 400000 ) ) );
			$this->assertSame( '', ob_get_contents() );
			$this->assertFalse( $stream['start'] );
		} finally {
			ob_end_clean();
		}
	}

	public function test_download_url_prueft_erlaubte_hosts_exakt_und_bleibt_ohne_liste_unveraendert(): void {
		$url_gueltig = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_url_gueltig' );
		$url_gueltig->setAccessible( true );
		$filter = static fn() => array( 'files.example.invalid' );
		add_filter( 'urinet_archiv_download_erlaubte_hosts', $filter );
		try {
			$this->assertTrue( $url_gueltig->invoke( null, 'https://files.example.invalid/dokument?token=synthetisch' ) );
			$this->assertFalse( $url_gueltig->invoke( null, 'https://other.example.invalid/dokument?token=synthetisch' ) );

			remove_filter( 'urinet_archiv_download_erlaubte_hosts', $filter );
			$wildcard = static fn() => array( '*.example.invalid' );
			add_filter( 'urinet_archiv_download_erlaubte_hosts', $wildcard );
			$this->assertFalse( $url_gueltig->invoke( null, 'https://files.example.invalid/dokument?token=synthetisch' ) );
		} finally {
			remove_filter( 'urinet_archiv_download_erlaubte_hosts', $filter );
			if ( isset( $wildcard ) ) {
				remove_filter( 'urinet_archiv_download_erlaubte_hosts', $wildcard );
			}
		}
		$this->assertTrue( $url_gueltig->invoke( null, 'https://files.example.invalid/dokument?token=synthetisch' ) );
	}

	public function test_fehlantworten_nicht_gecacht_und_nicht_ausgegeben(): void {
		$aufrufe = 0;
		$mock    = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return array(
				'response' => array( 'code' => 429 ),
				'body'     => '{"detail":"intern"}',
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		$antwort = Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'test' ) );
		Urinet_Archiv_Client::lesen( 'suche', array( 'q' => 'test' ) );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertWPError( $antwort );
		$this->assertStringNotContainsString( 'intern', $antwort->get_error_message() );
		$this->assertSame( 2, $aufrufe );
	}

	public function test_unerwartete_http_statuscodes_werden_abgelehnt_und_maskiert(): void {
		$status  = 201;
		$mock    = static function () use ( &$status ) {
			return array(
				'response' => array( 'code' => $status ),
				'body'     => '{"detail":"interne Antwort"}',
				'headers'  => array(),
			);
		};
		$grenzen = static fn() => array(
			'lesen' => 100,
			'suche' => 100,
		);
		add_filter( 'pre_http_request', $mock, 10, 3 );
		add_filter( 'urinet_archiv_rategrenzen', $grenzen );
		try {
			foreach ( array( 201, 206, 302, 500 ) as $http_status ) {
				$status  = $http_status;
				$antwort = Urinet_Archiv_Client::lesen( 'dokumente' );
				$this->assertWPError( $antwort );
				$this->assertSame( $http_status, $antwort->get_error_data()['status'] );
				$this->assertStringNotContainsString( 'interne Antwort', $antwort->get_error_message() );
			}
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
			remove_filter( 'urinet_archiv_rategrenzen', $grenzen );
		}
	}

	public function test_nicht_erreichbares_archiv_liefert_freundlichen_fehler(): void {
		$mock = static function () {
			return new WP_Error( 'http_request_failed', 'interne technische Angaben' );
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		$antwort = Urinet_Archiv_Client::lesen( 'dokumente' );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertWPError( $antwort );
		$this->assertStringContainsString( 'Bitte versuchen Sie es später erneut', $antwort->get_error_message() );
		$this->assertStringNotContainsString( 'interne technische Angaben', $antwort->get_error_message() );
	}

	public function test_ungueltige_antwort_wird_nicht_gecacht(): void {
		$aufrufe = 0;
		$mock    = static function () use ( &$aufrufe ) {
			++$aufrufe;
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => '{"treffer":null,"degradiert":false}',
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		$this->assertWPError( Urinet_Archiv_Client::lesen( 'suche' ) );
		$this->assertWPError( Urinet_Archiv_Client::lesen( 'suche' ) );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertSame( 2, $aufrufe );
	}

	public function test_leere_und_unvollstaendige_antworten_werden_abgelehnt_und_nicht_gecacht(): void {
		$aufrufe = 0;
		$koerper = array(
			'',
			'',
			'{}',
			'{}',
			'{"eintraege":[],"seite":0,"proSeite":20}',
			'{"eintraege":[],"seite":0,"proSeite":20}',
			'{"eintraege":"ungültig","seite":0,"proSeite":20,"gesamt":0}',
			'{"eintraege":[],"seite":"0","proSeite":20,"gesamt":0}',
			'{"reihen":[]}',
			'{"reihen":[],"klassifikationen":"ungültig"}',
			'{"treffer":[]}',
			'{"treffer":[],"degradiert":"false"}',
		);
		$mock    = static function () use ( &$aufrufe, $koerper ) {
			++$aufrufe;
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => $koerper[ $aufrufe - 1 ] ?? '',
				'headers'  => array(),
			);
		};
		$grenzen = static fn() => array(
			'lesen' => 100,
			'suche' => 100,
		);
		add_filter( 'pre_http_request', $mock, 10, 3 );
		add_filter( 'urinet_archiv_rategrenzen', $grenzen );
		try {
			$pfade = array( 'dokumente', 'dokumente', 'dokumente', 'dokumente', 'dokumente', 'dokumente', 'dokumente', 'dokumente', 'filter', 'filter', 'suche', 'suche' );
			foreach ( $pfade as $pfad ) {
				$antwort = Urinet_Archiv_Client::lesen( $pfad, 'suche' === $pfad ? array( 'q' => 'synthetisch' ) : array() );
				$this->assertWPError( $antwort );
				$this->assertSame( 'archiv_antwort', $antwort->get_error_code() );
			}
			$this->assertSame( 12, $aufrufe );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
			remove_filter( 'urinet_archiv_rategrenzen', $grenzen );
		}
	}

	public function test_client_lehnt_leere_json_antwort_ab(): void {
		$mock = static fn() => array(
			'response' => array( 'code' => 200 ),
			'body'     => '',
			'headers'  => array(),
		);
		add_filter( 'pre_http_request', $mock );
		try {
			$antwort = Urinet_Archiv_Client::anfrage( 'lesen', 'GET', 'dokumente' );
		} finally {
			remove_filter( 'pre_http_request', $mock );
		}
		$this->assertWPError( $antwort );
		$this->assertSame( 'archiv_antwort', $antwort->get_error_code() );
	}

	public function test_details_lehnt_leere_antwortobjekte_ab(): void {
		$mock = static fn() => array(
			'response' => array( 'code' => 200 ),
			'body'     => '{}',
			'headers'  => array(),
		);
		add_filter( 'pre_http_request', $mock );
		try {
			$antwort = Urinet_Archiv_Client::details( '11111111-2222-4333-8444-555555555555' );
		} finally {
			remove_filter( 'pre_http_request', $mock );
		}
		$this->assertWPError( $antwort );
		$this->assertSame( 'archiv_antwort', $antwort->get_error_code() );
	}

	public function test_problem_details_verwendet_feste_meldung_statt_detail(): void {
		$mock = static function () {
			return array(
				'response' => array( 'code' => 429 ),
				'body'     => '{"fehlercode":"BUDGET","detail":"intern"}',
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		$antwort = Urinet_Archiv_Client::lesen( 'suche' );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertWPError( $antwort );
		$this->assertStringContainsString( 'Chatbot ist ausgelastet', $antwort->get_error_message() );
		$this->assertStringNotContainsString( 'intern', $antwort->get_error_message() );
	}

	public function test_chat_zeigt_feste_budgetmeldung_aus_dem_problemcode(): void {
		$mock = static function () {
			return array(
				'response' => array( 'code' => 429 ),
				'body'     => '{"fehlercode":"BUDGET","detail":"intern"}',
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		$antwort = Urinet_Archiv_Client::chat( 'Synthetische Frage' );
		remove_filter( 'pre_http_request', $mock, 10 );
		$this->assertWPError( $antwort );
		$this->assertStringContainsString( 'Der Chatbot ist ausgelastet', $antwort->get_error_message() );
		$this->assertStringNotContainsString( 'intern', $antwort->get_error_message() );
	}

	public function test_feed_invalidiert_cache_vor_der_ausgabe_geaenderter_dokumente(): void {
		$versionen = array(
			'oeffentlich' => 0,
			'mitglieder'  => 0,
			'vorstand'    => 0,
		);
		update_option( Urinet_Archiv_Feed::CACHE_VERSION, $versionen );
		update_option( Urinet_Archiv_Feed::LESE_CURSOR, 'cursor-alt' );
		update_option( Urinet_Archiv_Feed::LESE_OK, time() - 600 );
		delete_transient( 'urinet_archiv_feed_wartezeit' );
		$cache = 'ua_' . hash( 'sha256', wp_json_encode( array( 'https://example.invalid', hash( 'sha256', $this->token ), 'dokumente', array(), 'oeffentlich', array( 0 ) ) ) );
		set_transient( $cache, array( 'eintraege' => array( array( 'id' => 'veraltet' ) ) ), 10 * MINUTE_IN_SECONDS );
		$mock = static function ( $preempt, $args, $url ) {
			if ( str_ends_with( (string) wp_parse_url( $url, PHP_URL_PATH ), '/aenderungen' ) ) {
				$body = array(
					'eintraege' => array(
						array(
							'dokumentId' => '00000000-0000-4000-8000-000000000001',
							'art'        => 'NICHT_SICHTBAR',
							'stufe'      => 'oeffentlich',
						),
					),
					'cursor'    => 'cursor-neu',
				);
			} else {
				$body = array(
					'eintraege' => array( array( 'id' => 'aktuell' ) ),
					'seite'     => 0,
					'proSeite'  => 20,
					'gesamt'    => 1,
				);
			}
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode( $body ),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$antwort = Urinet_Archiv_Client::lesen( 'dokumente' );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
		$this->assertSame( 'aktuell', $antwort['eintraege'][0]['id'] );
		$this->assertSame(
			array(
				'oeffentlich' => 1,
				'mitglieder'  => 1,
				'vorstand'    => 1,
			),
			get_option( Urinet_Archiv_Feed::CACHE_VERSION )
		);
	}

	public function test_feed_ausfall_gibt_keinen_veralteten_cache_zurueck(): void {
		update_option(
			Urinet_Archiv_Feed::CACHE_VERSION,
			array(
				'oeffentlich' => 0,
				'mitglieder'  => 0,
				'vorstand'    => 0,
			)
		);
		update_option( Urinet_Archiv_Feed::LESE_CURSOR, 'cursor-alt' );
		update_option( Urinet_Archiv_Feed::LESE_OK, time() - 600 );
		delete_transient( 'urinet_archiv_feed_wartezeit' );
		$cache = 'ua_' . hash( 'sha256', wp_json_encode( array( 'https://example.invalid', hash( 'sha256', $this->token ), 'dokumente', array(), 'oeffentlich', array( 0 ) ) ) );
		set_transient( $cache, array( 'eintraege' => array( array( 'id' => 'veraltet' ) ) ), 10 * MINUTE_IN_SECONDS );
		$mock = static function () {
			return new WP_Error( 'http_request_failed', 'synthetischer Ausfall' );
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			$antwort = Urinet_Archiv_Client::lesen( 'dokumente' );
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}
		$this->assertWPError( $antwort );
		$this->assertStringNotContainsString( 'veraltet', wp_json_encode( $antwort ) );
	}

	public function test_feed_fehler_invalidiert_cache_und_loescht_lesezeitpunkt(): void {
		update_option(
			Urinet_Archiv_Feed::CACHE_VERSION,
			array(
				'oeffentlich' => 0,
				'mitglieder'  => 0,
				'vorstand'    => 0,
			)
		);
		update_option( Urinet_Archiv_Feed::LESE_CURSOR, 'cursor-alt' );
		update_option( Urinet_Archiv_Feed::LESE_OK, time() - 600 );
		delete_transient( 'urinet_archiv_feed_wartezeit' );
		$mock = static fn() => new WP_Error( 'http_request_failed', 'synthetischer Ausfall' );
		add_filter( 'pre_http_request', $mock, 10, 3 );
		try {
			Urinet_Archiv_Feed::abrufen();
		} finally {
			remove_filter( 'pre_http_request', $mock, 10 );
		}

		$this->assertSame(
			array(
				'oeffentlich' => 1,
				'mitglieder'  => 1,
				'vorstand'    => 1,
			),
			get_option( Urinet_Archiv_Feed::CACHE_VERSION )
		);
		$this->assertFalse( get_option( Urinet_Archiv_Feed::LESE_OK, false ) );
		$this->assertNotFalse( get_transient( 'urinet_archiv_feed_wartezeit' ) );
	}

	public function test_erfassungsformular_nutzt_dokumentart_schema_und_sperrt_oeffentlich(): void {
		$werte                           = Urinet_Archiv_Einstellungen::werte();
		$werte['erfassung_schluessel']   = Urinet_Archiv_Einstellungen::verschluesseln( 'synthetisch-erfassung' );
		$werte['rolle_geschaeftsstelle'] = 'editor';
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'editor' ) ) );
		$mock = static function ( $preempt, $args, $url ) {
			$daten = str_ends_with( (string) wp_parse_url( $url, PHP_URL_PATH ), '/dokumentarten' )
				? array(
					array(
						'code'          => 'merkblatt',
						'name'          => 'Merkblatt',
						'pflichtfelder' => array( 'ausgabe', 'jahr' ),
						'zusatzSchema'  => array(
							'type'       => 'object',
							'required'   => array( 'ausgabe', 'jahr', 'zugriff' ),
							'properties' => array(
								'ausgabe'         => array(
									'type'  => 'string',
									'title' => 'Ausgabe',
								),
								'jahr'            => array(
									'type'  => 'integer',
									'title' => 'Jahr',
								),
								'zugriff'         => array( 'type' => 'string' ),
								'veroeffentlicht' => array( 'type' => 'boolean' ),
							),
						),
					),
				)
				: array(
					'eintraege' => array(),
					'seite'     => 0,
					'proSeite'  => 50,
					'gesamt'    => 0,
				);
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode( $daten ),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Nur der globale Zustand für den direkten Seitentest wird gesichert.
		$vorher = $_GET;
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Direkter Seitentest, keine eingehende Formübermittlung.
		$_GET['page'] = Urinet_Archiv_Erfassung::SEITE;
		try {
			ob_start();
			Urinet_Archiv_Erfassung::seite();
			$html = ob_get_clean();
		} finally {
			$_GET = $vorher;
			remove_filter( 'pre_http_request', $mock, 10 );
		}
		$this->assertStringContainsString( 'urinet_zusatz[merkblatt][ausgabe]', $html );
		$this->assertStringContainsString( 'urinet_zusatz[merkblatt][jahr]', $html );
		$this->assertStringNotContainsString( 'value="oeffentlich"', $html );
		$this->assertStringNotContainsString( 'urinet_zusatz[merkblatt][veroeffentlicht]', $html );
		$this->assertTrue( Urinet_Archiv_Erfassung::hat_zugriff() );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'administrator' ) ) );
		$this->assertFalse( Urinet_Archiv_Erfassung::hat_zugriff() );
		$werte['erfassung_schluessel'] = '';
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		wp_set_current_user( self::factory()->user->create( array( 'role' => 'editor' ) ) );
		$this->assertFalse( Urinet_Archiv_Erfassung::hat_zugriff() );
	}

	public function test_erfassungsdaten_normalisiert_das_art_schema_und_verbietet_oeffentlich(): void {
		$werte                         = Urinet_Archiv_Einstellungen::werte();
		$werte['erfassung_schluessel'] = Urinet_Archiv_Einstellungen::verschluesseln( 'synthetisch-erfassung' );
		update_option( Urinet_Archiv_Einstellungen::OPTION, $werte );
		$mock = static function () {
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode(
					array(
						array(
							'code'          => 'merkblatt',
							'name'          => 'Merkblatt',
							'pflichtfelder' => array( 'ausgabe', 'jahr' ),
							'zusatzSchema'  => array(
								'type'       => 'object',
								'required'   => array( 'ausgabe', 'jahr', 'zugriff' ),
								'properties' => array(
									'ausgabe'         => array( 'type' => 'string' ),
									'jahr'            => array( 'type' => 'integer' ),
									'zugriff'         => array( 'type' => 'string' ),
									'veroeffentlicht' => array( 'type' => 'boolean' ),
								),
							),
						),
					)
				),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		// phpcs:ignore WordPress.Security.NonceVerification.Missing -- Die private Parsermethode wird direkt im Unit-Test ausgeführt.
		$vorher  = $_POST;
		$eingabe = array(
			'urinet_daten'   => array(
				'art'             => 'merkblatt',
				'titel'           => 'Synthetisches Merkblatt',
				'datum'           => '2026-01-02',
				'vertraulichkeit' => 'NORMAL',
			),
			'urinet_tags'    => 'Bauen, Energie',
			'urinet_zusatz'  => array(
				'merkblatt' => array(
					'ausgabe' => 'Frühjahr',
					'jahr'    => '2026',
				),
			),
			'urinet_zugriff' => 'oeffentlich',
		);
		$method  = new ReflectionMethod( Urinet_Archiv_Erfassung::class, 'form_daten' );
		$method->setAccessible( true );
		try {
			$_POST  = $eingabe;
			$fehler = $method->invoke( null );
			$this->assertWPError( $fehler );
			$_POST['urinet_zugriff'] = 'mitglieder';
			$daten                   = $method->invoke( null );
		} finally {
			$_POST = $vorher;
			remove_filter( 'pre_http_request', $mock, 10 );
		}
		$this->assertSame( array( 'Bauen', 'Energie' ), $daten['tags'] );
		$this->assertSame(
			array(
				'ausgabe' => 'Frühjahr',
				'jahr'    => 2026,
				'zugriff' => 'mitglieder',
			),
			$daten['zusatz']
		);
	}

	public function test_upload_groesse_haelt_50_mib_grenze_ein(): void {
		$pruefen = new ReflectionMethod( Urinet_Archiv_Erfassung::class, 'datei_groesse_gueltig' );
		$pruefen->setAccessible( true );
		$grenze = Urinet_Archiv_Erfassung::MAX_DATEI_BYTES;

		$this->assertTrue( $pruefen->invoke( null, $grenze, $grenze ) );
		$this->assertFalse( $pruefen->invoke( null, $grenze + 1, $grenze + 1 ) );
		$this->assertFalse( $pruefen->invoke( null, 0, 0 ) );
		$this->assertFalse( $pruefen->invoke( null, false, 0 ) );
		$this->assertFalse( $pruefen->invoke( null, $grenze, $grenze - 1 ) );
	}

	public function test_liste_nutzt_oeffentliche_filter_und_seitennavigation(): void {
		update_option(
			Urinet_Archiv_Feed::CACHE_VERSION,
			array(
				'oeffentlich' => time(),
				'mitglieder'  => time(),
				'vorstand'    => time(),
			)
		);
		update_option( Urinet_Archiv_Feed::LESE_OK, time() );
		$aufrufe = array();
		$mock    = static function ( $preempt, $args, $url ) use ( &$aufrufe ) {
			$pfad = (string) wp_parse_url( $url, PHP_URL_PATH );
			if ( str_ends_with( $pfad, '/filter' ) ) {
				$daten = array(
					'reihen'           => array(
						array(
							'code' => 'MERKBLATT',
							'name' => 'Merkblätter',
						),
					),
					'klassifikationen' => array(
						array(
							'code'  => 'fachgebiet',
							'name'  => 'Fachgebiet',
							'werte' => array(
								array(
									'code' => 'bau',
									'name' => 'Bau',
								),
								array(
									'code' => 'energie',
									'name' => 'Energie',
								),
							),
						),
					),
				);
			} else {
				parse_str( (string) wp_parse_url( $url, PHP_URL_QUERY ), $parameter );
				$aufrufe[] = $parameter;
				$seite     = isset( $parameter['seite'] ) ? (int) $parameter['seite'] : 1;
				$daten     = array(
					'eintraege' => array(
						array(
							'id'    => 'dokument-' . ( 1 + ( $seite - 1 ) * 10 ),
							'titel' => 'Synthetisches Merkblatt',
						),
					),
					'seite'     => $seite,
					'proSeite'  => isset( $parameter['pro_seite'] ) ? (int) $parameter['pro_seite'] : 20,
					'gesamt'    => 21,
				);
			}
			return array(
				'response' => array( 'code' => 200 ),
				'body'     => wp_json_encode( $daten ),
				'headers'  => array(),
			);
		};
		add_filter( 'pre_http_request', $mock, 10, 3 );
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Read-only filter parameters for this direct render test.
		$vorher = $_GET;
		// phpcs:ignore WordPress.Security.NonceVerification.Recommended -- Read-only filter parameters for this direct render test.
		$_GET = array(
			'urinet_archiv_filter_fachgebiet' => 'bau',
			'urinet_archiv_jahr'              => '2026',
			'urinet_archiv_pro_seite'         => '10',
			'urinet_archiv_reihe'             => 'MERKBLATT',
			'urinet_archiv_seite'             => '2',
		);
		try {
			$html = Urinet_Archiv_Frontend::liste();
		} finally {
			$_GET = $vorher;
			remove_filter( 'pre_http_request', $mock, 10 );
		}

		$this->assertCount( 1, $aufrufe );
		$this->assertSame(
			array(
				'fachgebiet' => 'bau',
				'jahr'       => '2026',
				'pro_seite'  => '10',
				'reihe'      => 'MERKBLATT',
				'seite'      => '2',
				'sortierung' => 'datum_ab',
			),
			$aufrufe[0]
		);
		$this->assertStringContainsString( 'name="urinet_archiv_filter_fachgebiet"', $html );
		$this->assertStringContainsString( 'value="bau" selected=', $html );
		$this->assertStringContainsString( 'Seite 2 von 3', $html );
		$this->assertStringContainsString( 'rel="prev"', $html );
		$this->assertStringContainsString( 'rel="next"', $html );
		$html = html_entity_decode( $html, ENT_QUOTES );
		$this->assertStringContainsString( 'urinet_archiv_filter_fachgebiet=bau', $html );
		$this->assertStringContainsString( 'urinet_archiv_seite=3', $html );
	}

	public function test_download_slots_laufen_ab_und_loeschen_keine_fremde_lease(): void {
		$client  = str_repeat( 'a', 64 );
		$belegen = new ReflectionMethod( Urinet_Archiv_Client::class, 'request_slot_belegen' );
		$belegen->setAccessible( true );
		$freigeben = new ReflectionMethod( Urinet_Archiv_Client::class, 'request_slot_freigeben' );
		$freigeben->setAccessible( true );
		$erste  = null;
		$zweite = null;
		try {
			$erste  = $belegen->invoke( null, $client, 'datei' );
			$zweite = $belegen->invoke( null, $client, 'datei' );
			$this->assertNotNull( $erste );
			$this->assertNotNull( $zweite );
			$this->assertGreaterThan( time(), $erste['lease']['ablauf'] );
			$this->assertNull( $belegen->invoke( null, $client, 'datei' ) );

			$abgelaufen = array(
				'kennung' => 'abgelaufen',
				'ablauf'  => time() - 1,
			);
			update_option( $erste['name'], $abgelaufen, false );
			$erneuert = $belegen->invoke( null, $client, 'datei' );
			$this->assertSame( $erste['name'], $erneuert['name'] );
			$this->assertNotSame( $abgelaufen['kennung'], $erneuert['lease']['kennung'] );

			$ersetzt = array(
				'kennung' => 'anderer-request',
				'ablauf'  => time() + 1200,
			);
			update_option( $zweite['name'], $ersetzt, false );
			$freigeben->invoke( null, $zweite );
			$this->assertSame( $ersetzt, get_option( $zweite['name'] ) );

			update_option( $zweite['name'], time() - 1201, false );
			$erneuert_alt = $belegen->invoke( null, $client, 'datei' );
			$this->assertSame( $zweite['name'], $erneuert_alt['name'] );
		} finally {
			delete_option( 'ua_request_datei_' . $client . '_1' );
			delete_option( 'ua_request_datei_' . $client . '_2' );
		}
	}

	public function test_download_stream_uebernimmt_content_length_und_gibt_bloecke_aus(): void {
		$stream         = array(
			'inhalt' => '',
			'laenge' => '',
			'start'  => false,
			'typ'    => 'application/octet-stream',
			'status' => 200,
		);
		$header_methode = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_header_callback' );
		$header_methode->setAccessible( true );
		$argumente = array( &$stream );
		$header    = $header_methode->invokeArgs( null, $argumente );
		$header( null, "HTTP/1.1 200 OK\r\n" );
		$header( null, "Content-Type: application/pdf\r\n" );
		$header( null, "Content-Length: 1048580\r\n" );
		$this->assertSame( '1048580', $stream['laenge'] );
		$stream['laenge'] = '1048580';

		$write_methode = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_write_callback' );
		$write_methode->setAccessible( true );
		$argumente = array( &$stream );
		$write     = $write_methode->invokeArgs( null, $argumente );
		ob_start();
		try {
			$this->assertSame( 1048576, $write( null, str_repeat( 'x', 1048576 ) ) );
			$ausgabe = ob_get_contents();
		} finally {
			ob_end_clean();
		}

		$header_methode = new ReflectionMethod( Urinet_Archiv_Client::class, 'download_response_headers' );
		$header_methode->setAccessible( true );
		$header = $header_methode->invoke( null, $stream );
		$this->assertSame( 'application/octet-stream', $header['Content-Type'] );
		$this->assertSame( '1048580', $header['Content-Length'] );
		$this->assertSame( 'private, no-store', $header['Cache-Control'] );
		$this->assertSame( 'attachment', $header['Content-Disposition'] );
		$this->assertSame( 'nosniff', $header['X-Content-Type-Options'] );
		$this->assertSame( "sandbox; default-src 'none'", $header['Content-Security-Policy'] );
		$this->assertTrue( $stream['start'] );
		$this->assertSame( '', $stream['inhalt'] );
		$this->assertSame( 1048576, strlen( $ausgabe ) );
		$this->assertNotSame( (int) $header['Content-Length'], strlen( $ausgabe ) );
	}
}
