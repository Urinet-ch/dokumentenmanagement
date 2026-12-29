<?php

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

final class Urinet_Archiv_Client {
	private const REQUEST_SLOT_TTL = 1200;
	private const RATE_FENSTER     = MINUTE_IN_SECONDS;
	private const RATE_PRAEFIX     = 'ua_rate_';
	// Anfragen je Client-Hash und Minute; das Archiv lässt je Schlüssel 2 Suchen/s (Spitze 10) und 20 Lesezugriffe/s (Spitze 100) zu.
	private const RATE_GRENZEN = array(
		'suche' => 6,
		'lesen' => 60,
	);

	public static function chat( string $frage ) {
		$token = self::token( 'lesen' );
		if ( is_wp_error( $token ) ) {
			return $token;
		}
		$werte   = Urinet_Archiv_Einstellungen::werte();
		$antwort = wp_safe_remote_post(
			$werte['url'] . '/public/v1/chat',
			array(
				'headers'     => array(
					'Authorization'    => 'Bearer ' . $token,
					'X-Archiv-Zugriff' => Urinet_Archiv_Einstellungen::stufe(),
					'Content-Type'     => 'application/json',
					'Accept'           => 'text/event-stream',
					'X-Archiv-Client'  => self::client_hash(),
				),
				'timeout'     => 30,
				'redirection' => 0,
				'body'        => wp_json_encode( array( 'frage' => $frage ) ),
			)
		);
		if ( is_wp_error( $antwort ) ) {
			return self::nicht_verfuegbar();
		}
		$status = wp_remote_retrieve_response_code( $antwort );
		if ( 200 !== $status ) {
			return new WP_Error(
				'archiv_nicht_verfuegbar',
				self::fehlermeldung( $status, wp_remote_retrieve_body( $antwort ) ),
				array( 'status' => $status )
			);
		}
		return wp_remote_retrieve_body( $antwort );
	}

	public static function details( string $id ) {
		if ( ! self::dokument_id_gueltig( $id ) ) {
			return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
		}
		$id    = strtolower( $id );
		$token = self::token( 'lesen' );
		if ( is_wp_error( $token ) ) {
			return $token;
		}
		$slot = self::anfrage_zulassen( 'lesen' );
		if ( null === $slot ) {
			return self::grenze_erreicht();
		}

		try {
			$werte       = Urinet_Archiv_Einstellungen::werte();
			$stufe       = Urinet_Archiv_Einstellungen::stufe();
			$version     = Urinet_Archiv_Feed::cache_version( $stufe );
			$oeffentlich = 'oeffentlich' === $stufe;
			$cache       = $oeffentlich ? self::cache_schluessel( $werte, $token, 'dokumente/' . $id, array(), $stufe, $version ) : '';
			$treffer     = $oeffentlich ? get_transient( $cache ) : false;
			if ( false !== $treffer ) {
				if ( ! Urinet_Archiv_Feed::cache_sicher() ) {
					return self::nicht_verfuegbar();
				}
				$aktuelle_version = Urinet_Archiv_Feed::cache_version( $stufe );
				if ( $version !== $aktuelle_version ) {
					$version = $aktuelle_version;
					$cache   = self::cache_schluessel( $werte, $token, 'dokumente/' . $id, array(), $stufe, $version );
					$treffer = get_transient( $cache );
				}
				if ( false !== $treffer ) {
					return $treffer;
				}
			}

			$antwort = self::anfrage( 'lesen', 'GET', 'dokumente/' . rawurlencode( $id ) );
			if ( is_wp_error( $antwort ) ) {
				return $antwort;
			}
			$daten = $antwort['daten'];
			if ( ! is_array( $daten ) || array_is_list( $daten ) ) {
				return new WP_Error( 'archiv_antwort', 'Das Archiv hat eine ungültige Antwort geliefert. Bitte versuchen Sie es später erneut.' );
			}
			if ( $oeffentlich ) {
				set_transient( $cache, $daten, (int) $werte['cache_minuten'] * MINUTE_IN_SECONDS );
			}
			return $daten;
		} finally {
			self::request_slot_freigeben( $slot );
		}
	}

	public static function umleitung( string $url ) {
		$slot = self::anfrage_zulassen( 'lesen' );
		if ( null === $slot ) {
			return self::grenze_erreicht();
		}
		try {
			$antwort = self::anfrage( 'lesen', 'GET', 'umleitung', array( 'url' => $url ) );
			return is_wp_error( $antwort ) ? $antwort : $antwort['daten'];
		} finally {
			self::request_slot_freigeben( $slot );
		}
	}

	public static function ausliefern( string $id ): void {
		if ( ! self::dokument_id_gueltig( $id ) ) {
			nocache_headers();
			status_header( 404 );
			return;
		}
		$id    = strtolower( $id );
		$token = self::token( 'lesen' );
		if ( is_wp_error( $token ) ) {
			nocache_headers();
			status_header( 404 );
			return;
		}
		$lock = self::anfrage_zulassen( 'lesen', 'datei' );
		if ( null === $lock ) {
			nocache_headers();
			status_header( 429 );
			header( 'Retry-After: 60' );
			echo 'Zu viele Anfragen. Bitte versuchen Sie es später erneut.'; // phpcs:ignore WordPress.Security.EscapeOutput.OutputNotEscaped -- Feste Fehlermeldung.
			return;
		}
		nocache_headers();
		header( 'X-Content-Type-Options: nosniff' );
		$werte = Urinet_Archiv_Einstellungen::werte();
		$curl  = curl_init( $werte['url'] . '/public/v1/dokumente/' . rawurlencode( $id ) . '/datei' ); // phpcs:ignore WordPress.WP.AlternativeFunctions.curl_curl_init -- Streaming ohne temporäre Datei ist für diesen Download erforderlich.
		if ( false === $curl ) {
			self::request_slot_freigeben( $lock );
			status_header( 404 );
			return;
		}
		$stream = array(
			'inhalt' => '',
			'laenge' => '',
			'start'  => false,
			'typ'    => 'application/octet-stream',
			'status' => 0,
		);
		curl_setopt_array( // phpcs:ignore WordPress.WP.AlternativeFunctions.curl_curl_setopt_array -- Streaming ohne temporäre Datei ist für diesen Download erforderlich.
			$curl,
			self::download_curl_optionen( $token, $stream )
		);
		$ok     = curl_exec( $curl ); // phpcs:ignore WordPress.WP.AlternativeFunctions.curl_curl_exec -- Streaming ohne temporäre Datei ist für diesen Download erforderlich.
		$status = (int) curl_getinfo( $curl, CURLINFO_RESPONSE_CODE ); // phpcs:ignore WordPress.WP.AlternativeFunctions.curl_curl_getinfo -- Streaming ohne temporäre Datei ist für diesen Download erforderlich.
		$error  = curl_error( $curl ); // phpcs:ignore WordPress.WP.AlternativeFunctions.curl_curl_error -- Streaming ohne temporäre Datei ist für diesen Download erforderlich.
		if ( false === $ok || '' !== $error ) {
			self::request_slot_freigeben( $lock );
			if ( ! $stream['start'] ) {
				status_header( 404 );
			}
			return;
		}
		if ( 429 === $status ) {
			status_header( 429 );
			header( 'Retry-After: 60' );
			header( 'Content-Type: text/plain; charset=utf-8' );
			echo 'Zu viele Anfragen. Bitte versuchen Sie es später erneut.'; // phpcs:ignore WordPress.Security.EscapeOutput.OutputNotEscaped -- Feste Fehlermeldung.
			self::request_slot_freigeben( $lock );
			return;
		}
		if ( 200 === $status ) {
			$json = json_decode( $stream['inhalt'], true );
			if ( is_array( $json ) && isset( $json['url'] ) && is_string( $json['url'] ) && self::download_url_gueltig( $json['url'] ) ) {
				wp_redirect( esc_url_raw( $json['url'] ), 302 ); // phpcs:ignore WordPress.Security.SafeRedirect.wp_redirect_wp_redirect -- Die API liefert eine vorsignierte Object-Storage-URL.
				self::request_slot_freigeben( $lock );
				return;
			}
		}
		if ( in_array( $status, array( 301, 302 ), true ) ) {
			self::request_slot_freigeben( $lock );
			status_header( 404 );
			return;
		}
		if ( ! $stream['start'] ) {
			if ( 200 === $status && 'application/json' !== strtolower( strtok( $stream['typ'], ';' ) ) ) {
				status_header( 200 );
				self::download_sende_header( $stream );
				echo $stream['inhalt']; // phpcs:ignore WordPress.Security.EscapeOutput.OutputNotEscaped -- Binärdaten des Archivs.
			} else {
				status_header( 404 );
			}
		}
		self::request_slot_freigeben( $lock );
	}

	private static function download_curl_optionen( string $token, array &$stream ): array {
		return array(
			CURLOPT_HTTPHEADER      => array( 'Authorization: Bearer ' . $token, 'X-Archiv-Zugriff: ' . Urinet_Archiv_Einstellungen::stufe() ),
			CURLOPT_PROTOCOLS       => CURLPROTO_HTTPS,
			CURLOPT_REDIR_PROTOCOLS => CURLPROTO_HTTPS,
			CURLOPT_FOLLOWLOCATION  => false,
			CURLOPT_TIMEOUT         => 900,
			CURLOPT_HEADERFUNCTION  => self::download_header_callback( $stream ),
			CURLOPT_WRITEFUNCTION   => self::download_write_callback( $stream ),
		);
	}

	private static function anfrage_zulassen( string $bereich, string $pool = 'lesen' ): ?array {
		$client = self::client_hash();
		$slot   = self::request_slot_belegen( $client, $pool );
		if ( null !== $slot && ! self::rate_zaehlen( $client, $bereich, time() ) ) {
			self::request_slot_freigeben( $slot );
			return null;
		}
		if ( null !== $slot ) {
			// Bricht die Verbindung oder das Skript ab, laufen weder finally noch der Rest der Methode.
			// Freigegeben wird nur die eigene Lease, ein zweites Freigeben bleibt deshalb wirkungslos.
			register_shutdown_function( static fn() => self::request_slot_freigeben( $slot ) );
		}
		return $slot;
	}

	private static function rate_grenze( string $bereich ): int {
		$grenzen = apply_filters( 'urinet_archiv_rategrenzen', self::RATE_GRENZEN );
		$wert    = is_array( $grenzen ) ? ( $grenzen[ $bereich ] ?? null ) : null;
		return is_int( $wert ) && $wert > 0 ? $wert : self::RATE_GRENZEN[ $bereich ];
	}

	/**
	 * Zählt eine Anfrage im laufenden Zeitfenster. Prüfen und Erhöhen geschehen in einer einzigen
	 * Datenbankanweisung, damit die Grenze auch bei parallelen Anfragen hält. Datenbankfehler sperren.
	 */
	private static function rate_zaehlen( string $client, string $bereich, int $jetzt ): bool {
		global $wpdb;

		$fenster = intdiv( $jetzt, self::RATE_FENSTER );
		$zaehlen = $wpdb->prepare(
			"INSERT INTO %i (option_name, option_value, autoload) VALUES (%s, '1', 'no') ON DUPLICATE KEY UPDATE option_value = IF(CAST(option_value AS UNSIGNED) < %d, CAST(option_value AS UNSIGNED) + 1, option_value)",
			$wpdb->options,
			self::RATE_PRAEFIX . $fenster . '_' . $bereich . '_' . $client,
			self::rate_grenze( $bereich )
		);
		// phpcs:disable WordPress.DB.DirectDatabaseQuery.DirectQuery,WordPress.DB.DirectDatabaseQuery.NoCaching,WordPress.DB.PreparedSQL.NotPrepared -- Atomarer Zähler am Options-Cache vorbei; $zaehlen ist oben vorbereitet.
		$zeilen = $wpdb->query( $zaehlen );
		if ( false === $zeilen ) {
			// Ein Deadlock zwischen parallelen Anfragen ist vorübergehend; einmal wiederholen.
			$zeilen = $wpdb->query( $zaehlen );
		}
		if ( 1 === $zeilen ) {
			// Jeder neue Zähler räumt alte Fenster auf; so bleibt die Zahl der Zeilen ohne Cron begrenzt.
			// Das vorherige Fenster bleibt stehen, weil an der Minutengrenze noch Anfragen dafür laufen können.
			$wpdb->query(
				$wpdb->prepare(
					'DELETE FROM %i WHERE option_name LIKE %s AND option_name < %s ORDER BY option_name LIMIT 100',
					$wpdb->options,
					$wpdb->esc_like( self::RATE_PRAEFIX ) . '%',
					self::RATE_PRAEFIX . ( $fenster - 1 )
				)
			);
		}
		// phpcs:enable WordPress.DB.DirectDatabaseQuery.DirectQuery,WordPress.DB.DirectDatabaseQuery.NoCaching,WordPress.DB.PreparedSQL.NotPrepared
		// MySQL meldet 1 für einen neuen, 2 für einen erhöhten und 0 für einen unveränderten (vollen) Zähler.
		return 1 === $zeilen || 2 === $zeilen;
	}

	/**
	 * Belegt einen von zwei Plätzen. Dateien («datei») und übrige Lesezugriffe («lesen») haben eigene
	 * Plätze, damit lange Downloads Suche und Listen nicht sperren.
	 */
	private static function request_slot_belegen( string $client, string $pool ): ?array {
		global $wpdb;

		$jetzt = time();
		foreach ( array( 1, 2 ) as $nummer ) {
			$name  = 'ua_request_' . $pool . '_' . $client . '_' . $nummer;
			$lease = array(
				'kennung' => wp_generate_uuid4(),
				'ablauf'  => $jetzt + self::REQUEST_SLOT_TTL,
			);
			if ( add_option( $name, $lease, '', 'no' ) ) {
				return array(
					'name'  => $name,
					'lease' => $lease,
				);
			}

			$vorhanden = get_option( $name );
			$ablauf    = is_array( $vorhanden ) && isset( $vorhanden['ablauf'] )
				? (int) $vorhanden['ablauf']
				: ( is_numeric( $vorhanden ) ? (int) $vorhanden + self::REQUEST_SLOT_TTL : PHP_INT_MAX );
			if ( $ablauf > $jetzt ) {
				continue;
			}
			// phpcs:ignore WordPress.DB.DirectDatabaseQuery.DirectQuery -- Compare-and-delete keeps another request's replacement lease intact.
			$geloescht = $wpdb->delete(
				$wpdb->options,
				array(
					'option_name'  => $name,
					'option_value' => maybe_serialize( $vorhanden ),
				),
				array( '%s', '%s' )
			);
			if ( 1 !== $geloescht ) {
				continue;
			}
			wp_cache_delete( $name, 'options' );
			if ( add_option( $name, $lease, '', 'no' ) ) {
				return array(
					'name'  => $name,
					'lease' => $lease,
				);
			}
		}
		return null;
	}

	private static function request_slot_freigeben( array $slot ): void {
		global $wpdb;

		// phpcs:ignore WordPress.DB.DirectDatabaseQuery.DirectQuery -- Release only the lease owned by this request.
		$geloescht = $wpdb->delete(
			$wpdb->options,
			array(
				'option_name'  => $slot['name'],
				'option_value' => maybe_serialize( $slot['lease'] ),
			),
			array( '%s', '%s' )
		);
		if ( 1 === $geloescht ) {
			wp_cache_delete( $slot['name'], 'options' );
		}
	}

	private static function download_header_callback( array &$stream ): Closure {
		return static function ( $handle, string $header ) use ( &$stream ): int {
			$zeile = trim( $header );
			if ( preg_match( '~^HTTP/\S+\s+([0-9]{3})~i', $zeile, $treffer ) ) {
				$stream['status'] = (int) $treffer[1];
			}
			if ( preg_match( '/^Content-Type:\s*(.+)$/i', $zeile, $treffer ) ) {
				$stream['typ'] = trim( $treffer[1] );
			}
			if ( preg_match( '/^Content-Length:\s*(\d+)$/i', $zeile, $treffer ) ) {
				$stream['laenge'] = $treffer[1];
			}
			return strlen( $header );
		};
	}

	private static function download_write_callback( array &$stream ): Closure {
		return static function ( $handle, string $chunk ) use ( &$stream ): int {
			if ( 200 !== $stream['status'] ) {
				if ( strlen( $stream['inhalt'] ) + strlen( $chunk ) > 1048576 ) {
					return 0;
				}
				$stream['inhalt'] .= $chunk;
				return strlen( $chunk );
			}
			if ( ! $stream['start'] ) {
				$stream['inhalt'] .= $chunk;
				if ( strlen( $stream['inhalt'] ) < 1048576 ) {
					return strlen( $chunk );
				}
				if ( ! headers_sent() ) {
					status_header( 200 );
					self::download_sende_header( $stream );
				}
				echo $stream['inhalt']; // phpcs:ignore WordPress.Security.EscapeOutput.OutputNotEscaped -- Binärdaten des Archivs.
				$stream['inhalt'] = '';
				$stream['start']  = true;
			} else {
				echo $chunk; // phpcs:ignore WordPress.Security.EscapeOutput.OutputNotEscaped -- Binärdaten des Archivs.
			}
			return strlen( $chunk );
		};
	}

	private static function download_response_headers( array $stream ): array {
		$header = array(
			'Cache-Control'           => 'private, no-store',
			'Content-Disposition'     => 'attachment',
			'Content-Security-Policy' => "sandbox; default-src 'none'",
			'Content-Type'            => 'application/octet-stream',
			'X-Content-Type-Options'  => 'nosniff',
		);
		if ( '' !== $stream['laenge'] ) {
			$header['Content-Length'] = $stream['laenge'];
		}
		return $header;
	}

	private static function download_sende_header( array $stream ): void {
		foreach ( self::download_response_headers( $stream ) as $name => $wert ) {
			header( $name . ': ' . $wert );
		}
	}

	private static function client_hash(): string {
		$kennung = isset( $_SERVER['REMOTE_ADDR'] ) && is_string( $_SERVER['REMOTE_ADDR'] )
			? trim( wp_unslash( $_SERVER['REMOTE_ADDR'] ) ) // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized
			: '';
		if ( ! filter_var( $kennung, FILTER_VALIDATE_IP ) ) {
			$kennung = 'anonym';
		} else {
			$kennung = self::proxy_client_ip( $kennung );
		}
		$gepackt = inet_pton( $kennung );
		if ( false !== $gepackt && 16 === strlen( $gepackt ) ) {
			if ( str_repeat( "\0", 10 ) . "\xff\xff" === substr( $gepackt, 0, 12 ) ) {
				$kennung = inet_ntop( substr( $gepackt, 12 ) );
			} else {
				$netz = inet_ntop( substr( $gepackt, 0, 8 ) . str_repeat( "\0", 8 ) );
				if ( false !== $netz ) {
					$kennung = $netz;
				}
			}
		}
		return hash_hmac( 'sha256', $kennung, wp_salt( 'auth' ) . gmdate( 'Y-m-d' ) );
	}

	private static function proxy_client_ip( string $peer ): string {
		$header  = apply_filters( 'urinet_archiv_client_ip_header', '' );
		$proxies = apply_filters( 'urinet_archiv_vertrauenswuerdige_proxies', array() );
		if ( ! is_string( $header ) || ! preg_match( '/^HTTP_[A-Z0-9_]{1,96}$/', $header )
			|| ! is_array( $proxies )
		) {
			return $peer;
		}

		$peer_bin = inet_pton( $peer );
		foreach ( $proxies as $proxy ) {
			if ( ! is_string( $proxy ) || ! filter_var( $proxy, FILTER_VALIDATE_IP ) ) {
				continue;
			}
			$proxy_bin = inet_pton( $proxy );
			if ( false === $peer_bin || false === $proxy_bin || $peer_bin !== $proxy_bin ) {
				continue;
			}
			if ( ! isset( $_SERVER[ $header ] ) || ! is_string( $_SERVER[ $header ] ) ) {
				return $peer;
			}
			$client = trim( wp_unslash( $_SERVER[ $header ] ) ); // phpcs:ignore WordPress.Security.ValidatedSanitizedInput.InputNotSanitized
			return filter_var( $client, FILTER_VALIDATE_IP ) ? $client : $peer;
		}
		return $peer;
	}

	public static function lesen( string $pfad, array $parameter = array() ) {
		if ( ! in_array( $pfad, array( 'dokumente', 'suche', 'filter' ), true ) || count( $parameter ) > 32 ) {
			return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
		}
		foreach ( $parameter as $name => $wert ) {
			if ( ! is_string( $name ) || ! preg_match( '/^[a-z][a-z0-9_]{0,63}$/', $name ) || ! is_scalar( $wert ) || strlen( (string) $wert ) > 2000 ) {
				return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
			}
		}
		ksort( $parameter );
		$werte   = Urinet_Archiv_Einstellungen::werte();
		$stufe   = Urinet_Archiv_Einstellungen::stufe();
		$version = Urinet_Archiv_Feed::cache_version( $stufe );
		$token   = self::token( 'lesen' );
		if ( is_wp_error( $token ) ) {
			return $token;
		}
		$slot = self::anfrage_zulassen( 'suche' === $pfad ? 'suche' : 'lesen' );
		if ( null === $slot ) {
			return self::grenze_erreicht();
		}

		try {
			$oeffentlich = 'oeffentlich' === $stufe;
			$cache       = $oeffentlich ? self::cache_schluessel( $werte, $token, $pfad, $parameter, $stufe, $version ) : '';
			$treffer     = $oeffentlich ? get_transient( $cache ) : false;
			if ( false !== $treffer ) {
				if ( ! Urinet_Archiv_Feed::cache_sicher() ) {
					return self::nicht_verfuegbar();
				}
				$aktuelle_version = Urinet_Archiv_Feed::cache_version( $stufe );
				if ( $version !== $aktuelle_version ) {
					$version = $aktuelle_version;
					$cache   = self::cache_schluessel( $werte, $token, $pfad, $parameter, $stufe, $version );
					$treffer = get_transient( $cache );
				}
				if ( false !== $treffer ) {
					return $treffer;
				}
			}

			$antwort = self::anfrage( 'lesen', 'GET', $pfad, $parameter );
			if ( is_wp_error( $antwort ) ) {
				return $antwort;
			}
			$daten   = $antwort['daten'];
			$pflicht = array(
				'dokumente' => array( 'eintraege', 'seite', 'proSeite', 'gesamt' ),
				'suche'     => array( 'treffer', 'degradiert' ),
				'filter'    => array( 'reihen', 'klassifikationen' ),
			);
			if ( array_diff( $pflicht[ $pfad ], array_keys( $daten ) )
				|| ( 'dokumente' === $pfad && ( ! is_array( $daten['eintraege'] ) || ! is_int( $daten['seite'] ) || ! is_int( $daten['proSeite'] ) || ! is_int( $daten['gesamt'] ) ) )
				|| ( 'suche' === $pfad && ( ! is_array( $daten['treffer'] ) || ! is_bool( $daten['degradiert'] ) ) )
				|| ( 'filter' === $pfad && ( ! is_array( $daten['reihen'] ) || ! is_array( $daten['klassifikationen'] ) ) )
			) {
				return new WP_Error( 'archiv_antwort', 'Das Archiv hat eine ungültige Antwort geliefert. Bitte versuchen Sie es später erneut.' );
			}
			if ( $oeffentlich ) {
				set_transient( $cache, $daten, (int) $werte['cache_minuten'] * MINUTE_IN_SECONDS );
			}
			return $daten;
		} finally {
			self::request_slot_freigeben( $slot );
		}
	}

	public static function dokument_id_gueltig( string $id ): bool {
		return 1 === preg_match( '/\A[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}\z/i', $id );
	}

	private static function cache_schluessel( array $werte, string $token, string $pfad, array $parameter, string $stufe, array $version ): string {
		return 'ua_' . hash( 'sha256', wp_json_encode( array( $werte['url'], hash( 'sha256', $token ), $pfad, $parameter, $stufe, $version ) ) );
	}

	private static function grenze_erreicht(): WP_Error {
		return new WP_Error(
			'archiv_beschaeftigt',
			'Gerade sind viele Anfragen aktiv. Bitte versuchen Sie es später erneut.',
			array( 'status' => 429 )
		);
	}

	private static function download_url_gueltig( string $url ): bool {
		$teile = wp_parse_url( $url );
		return strlen( $url ) <= 8192
			&& esc_url_raw( $url, array( 'https' ) ) === $url
			&& is_array( $teile )
			&& 'https' === ( $teile['scheme'] ?? '' )
			&& ! empty( $teile['host'] )
			&& is_string( $teile['host'] )
			&& ! isset( $teile['user'] )
			&& ! isset( $teile['pass'] )
			&& ! isset( $teile['fragment'] )
			&& self::download_host_erlaubt( $teile['host'] );
	}

	private static function download_host_erlaubt( string $host ): bool {
		$erlaubte_hosts = defined( 'URINET_ARCHIV_DOWNLOAD_ERLAUBTE_HOSTS' )
			? constant( 'URINET_ARCHIV_DOWNLOAD_ERLAUBTE_HOSTS' )
			: null;
		$erlaubte_hosts = apply_filters( 'urinet_archiv_download_erlaubte_hosts', $erlaubte_hosts );

		if ( null === $erlaubte_hosts ) {
			return true;
		}
		if ( ! is_array( $erlaubte_hosts ) ) {
			return false;
		}

		$host = strtolower( $host );
		foreach ( $erlaubte_hosts as $erlaubter_host ) {
			if ( is_string( $erlaubter_host ) && ! str_contains( $erlaubter_host, '*' ) && strtolower( $erlaubter_host ) === $host ) {
				return true;
			}
		}
		return false;
	}

	public static function erfassung( string $methode, string $pfad, array $parameter = array(), ?array $daten = null, ?string $etag = null, ?string $bearbeiter = null, ?array $datei = null ) {
		if ( ! self::erfassungspfad_gueltig( $pfad ) || count( $parameter ) > 32 ) {
			return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
		}
		return self::anfrage( 'erfassung', $methode, 'erfassung/' . $pfad, $parameter, $daten, $etag, $bearbeiter, $datei );
	}

	public static function anfrage( string $bereich, string $methode, string $pfad, array $parameter = array(), ?array $daten = null, ?string $etag = null, ?string $bearbeiter = null, ?array $datei = null ) {
		if ( ! in_array( $bereich, array( 'lesen', 'erfassung' ), true )
			|| ! in_array( $methode, array( 'GET', 'POST', 'PATCH', 'PUT' ), true )
			|| ! preg_match( '~^[a-z0-9/_-]{1,160}$~', $pfad )
			|| str_contains( $pfad, '..' )
			|| count( $parameter ) > 32
			|| ( null !== $bearbeiter && ! preg_match( '~^[A-Za-z0-9._:@-]{1,64}$~', $bearbeiter ) )
			|| ( null !== $datei && ! extension_loaded( 'curl' ) )
		) {
			return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
		}
		foreach ( $parameter as $name => $wert ) {
			if ( ! is_string( $name ) || ! preg_match( '/^[a-z][a-z0-9_]{0,63}$/', $name ) || ! is_scalar( $wert ) || strlen( (string) $wert ) > 2000 ) {
				return new WP_Error( 'anfrage_ungueltig', 'Die Anfrage ist ungültig.' );
			}
		}
		$token = self::token( $bereich );
		if ( is_wp_error( $token ) ) {
			return $token;
		}
		$werte = Urinet_Archiv_Einstellungen::werte();
		$kopf  = array(
			'Authorization'   => 'Bearer ' . $token,
			'Accept'          => 'application/json',
			'X-Archiv-Client' => self::client_hash(),
		);
		if ( 'lesen' === $bereich ) {
			$kopf['X-Archiv-Zugriff'] = Urinet_Archiv_Einstellungen::stufe();
		}
		if ( null !== $etag && '' !== $etag ) {
			$kopf['If-Match'] = $etag;
		}
		if ( null !== $bearbeiter ) {
			$kopf['X-Archiv-Bearbeiter'] = $bearbeiter;
		}
		$inhalt = null === $datei ? ( null === $daten ? null : wp_json_encode( $daten ) ) : self::multipart( $datei );
		if ( is_wp_error( $inhalt ) ) {
			return $inhalt;
		}
		if ( null !== $daten && null === $datei ) {
			$kopf['Content-Type'] = 'application/json; charset=utf-8';
		}
		$url     = $werte['url'] . '/public/v1/' . $pfad;
		$antwort = wp_safe_remote_request(
			add_query_arg( $parameter, $url ),
			array(
				'method'              => $methode,
				'headers'             => $kopf,
				'timeout'             => 30,
				'redirection'         => 0,
				'limit_response_size' => 1048576,
				'body'                => $inhalt,
			)
		);
		if ( is_wp_error( $antwort ) ) {
			return self::nicht_verfuegbar();
		}
		$status = wp_remote_retrieve_response_code( $antwort );
		$body   = wp_remote_retrieve_body( $antwort );
		if ( ! in_array( $status, array( 200, 202, 204 ), true ) ) {
			return new WP_Error( 'archiv_nicht_verfuegbar', self::fehlermeldung( $status, $body ), array( 'status' => $status ) );
		}
		$decoded = array();
		if ( 204 !== $status ) {
			$decoded = json_decode( $body, true );
			if ( ! is_array( $decoded ) ) {
				return new WP_Error( 'archiv_antwort', 'Das Archiv hat eine ungültige Antwort geliefert. Bitte versuchen Sie es später erneut.' );
			}
		}
		return array(
			'daten'  => $decoded,
			'etag'   => (string) wp_remote_retrieve_header( $antwort, 'etag' ),
			'status' => $status,
		);
	}

	public static function token( string $bereich ) {
		$werte = Urinet_Archiv_Einstellungen::werte();
		$feld  = 'erfassung' === $bereich ? 'erfassung_schluessel' : 'lese_schluessel';
		try {
			$token = Urinet_Archiv_Einstellungen::entschluesseln( $werte[ $feld ] );
		} catch ( RuntimeException $fehler ) {
			return new WP_Error( 'konfiguration', 'Das Archiv ist momentan nicht verfügbar. Bitte versuchen Sie es später erneut.' );
		}
		if ( '' === $token || '' === $werte['url'] ) {
			return new WP_Error( 'konfiguration', 'Das Archiv ist momentan nicht verfügbar. Bitte versuchen Sie es später erneut.' );
		}
		return $token;
	}

	public static function nicht_verfuegbar(): WP_Error {
		return new WP_Error( 'archiv_nicht_verfuegbar', 'Das Archiv ist momentan nicht verfügbar. Bitte versuchen Sie es später erneut.' );
	}

	private static function multipart( array $datei ) {
		if ( ! isset( $datei['pfad'], $datei['referenz'] ) || ! is_string( $datei['pfad'] ) || ! is_string( $datei['referenz'] )
			|| ! is_file( $datei['pfad'] ) || ! is_readable( $datei['pfad'] )
		) {
			return new WP_Error( 'datei_ungueltig', 'Die Datei konnte nicht gelesen werden.' );
		}
		// cURL streams the PHP upload temporary file; the archive never receives a user-controlled filename.
		return array(
			'datei'    => new CURLFile( $datei['pfad'], (string) ( $datei['typ'] ?? 'application/octet-stream' ), 'upload' ),
			'referenz' => $datei['referenz'],
			'hinweis'  => (string) ( $datei['hinweis'] ?? '' ),
		);
	}

	private static function fehlermeldung( int $status, string $body ): string {
		if ( 429 === $status ) {
			$problem = json_decode( $body, true );
			if ( is_array( $problem ) && 'BUDGET' === ( $problem['fehlercode'] ?? '' ) ) {
				return 'Der Chatbot ist ausgelastet – die Suche funktioniert weiterhin.';
			}
			return 'Gerade sind viele Anfragen aktiv. Bitte versuchen Sie es später erneut.';
		}
		return 'Das Archiv ist momentan nicht verfügbar. Bitte versuchen Sie es später erneut.';
	}

	private static function erfassungspfad_gueltig( string $pfad ): bool {
		return in_array( $pfad, array( 'aenderungen', 'dokumente', 'dokumentarten', 'eingangskorb' ), true )
			|| ( preg_match( '~^dokumente/([a-f0-9-]{36})(?:/(?:bestaetigen|datei|veroeffentlichen|zurueckziehen|wiederholen))?$~i', $pfad, $treffer )
				&& self::dokument_id_gueltig( $treffer[1] ) )
			|| preg_match( '~^bearbeiter/[A-Za-z0-9._:@-]{1,64}$~', $pfad );
	}
}
