<?php

if ( ! defined( 'WP_UNINSTALL_PLUGIN' ) ) {
	exit;
}

global $wpdb;

$urinet_archiv_multisite = is_multisite();
$urinet_archiv_sites     = $urinet_archiv_multisite
	? get_sites(
		array(
			'fields' => 'ids',
			'number' => 0,
		)
	)
	: array( get_current_blog_id() );
foreach ( $urinet_archiv_sites as $urinet_archiv_site_id ) {
	if ( $urinet_archiv_multisite ) {
		switch_to_blog( (int) $urinet_archiv_site_id );
	}

	// Entfernt nur kurzlebige Zähler und Sperren; ua_download_ stammt aus früheren Plugin-Versionen.
	foreach ( array( 'ua_rate_', 'ua_request_', 'ua_download_' ) as $urinet_archiv_praefix ) {
		// phpcs:ignore WordPress.DB.DirectDatabaseQuery.DirectQuery,WordPress.DB.DirectDatabaseQuery.NoCaching -- Die Namen enthalten Client-Hashes und sind nur über das Präfix auffindbar.
		$wpdb->query( $wpdb->prepare( 'DELETE FROM %i WHERE option_name LIKE %s', $wpdb->options, $wpdb->esc_like( $urinet_archiv_praefix ) . '%' ) );
	}

	if ( $urinet_archiv_multisite ) {
		restore_current_blog();
	}
}
