require 'yaml'
require 'json'
require 'date'
require 'time'

vertrag = YAML.safe_load(File.read(File.join(__dir__, '../../../docs/schnittstelle/public-v1.yaml')), aliases: true)
schemas = vertrag.fetch('components').fetch('schemas')
handbuch = File.read(File.join(__dir__, '../../../docs/schnittstelle/handbuch.md'))
beispiel_schemata = {
  'Dokumente auflisten' => 'WebseiteDokumentListe',
  'Dokumente suchen' => 'WebseiteSuchergebnis',
  'Dokumentdetails abrufen' => 'WebseiteDokumentDetails',
  'Filterwerte abrufen' => 'WebseiteFilter',
  'Änderungen abrufen' => 'WebseiteAenderungen',
  'Alte URL auf ein Dokument abbilden' => 'WebseiteUmleitung',
  'Öffentlicher Datei-Link oder geschützter Stream' => 'WebseiteDateiLink'
}

def schema_fehler(wert, schema, schemata, pfad)
  return [] unless schema.is_a?(Hash)

  if schema['$ref']
    name = schema.fetch('$ref').split('/').last
    return schema_fehler(wert, schemata.fetch(name), schemata, pfad)
  end

  alternativen = schema['anyOf'] || schema['oneOf']
  if alternativen
    return [] if alternativen.any? { |alternative| schema_fehler(wert, alternative, schemata, pfad).empty? }

    return ["#{pfad}: passt zu keiner Schema-Alternative"]
  end

  fehler = []
  typen = Array(schema['type']).compact
  if !typen.empty? && typen.none? { |typ| typ_passt?(wert, typ) }
    return ["#{pfad}: unerwarteter Werttyp"]
  end
  if wert.is_a?(String)
    fehler << "#{pfad}: länger als maxLength" if schema['maxLength'] && wert.length > schema['maxLength']
    fehler << "#{pfad}: kürzer als minLength" if schema['minLength'] && wert.length < schema['minLength']
    if schema['format'] && !format_passt?(wert, schema.fetch('format'))
      fehler << "#{pfad}: verletzt format #{schema.fetch('format')}"
    end
  end
  if wert.is_a?(Numeric)
    fehler << "#{pfad}: kleiner als minimum" if schema['minimum'] && wert < schema['minimum']
    fehler << "#{pfad}: grösser als maximum" if schema['maximum'] && wert > schema['maximum']
  end
  if schema['enum'] && !schema.fetch('enum').include?(wert)
    fehler << "#{pfad}: Wert ist nicht in enum"
  end

  if wert.is_a?(Hash)
    schema.fetch('required', []).each do |name|
      fehler << "#{pfad}.#{name}: Pflichtfeld fehlt" unless wert.key?(name)
    end
    schema.fetch('properties', {}).each do |name, eigenschaft|
      fehler.concat(schema_fehler(wert[name], eigenschaft, schemata, "#{pfad}.#{name}")) if wert.key?(name)
    end
  elsif wert.is_a?(Array) && schema['items']
    wert.each_with_index do |element, index|
      fehler.concat(schema_fehler(element, schema.fetch('items'), schemata, "#{pfad}[#{index}]"))
    end
  end

  fehler
end

def format_passt?(wert, format)
  case format
  when 'date'
    Date.iso8601(wert)
  when 'date-time'
    Time.iso8601(wert)
  when 'uuid'
    wert.match?(/\A[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\z/i)
  else
    true
  end
rescue ArgumentError
  false
end

def typ_passt?(wert, typ)
  case typ
  when 'array'
    wert.is_a?(Array)
  when 'boolean'
    wert == true || wert == false
  when 'integer'
    wert.is_a?(Integer)
  when 'number'
    wert.is_a?(Numeric)
  when 'null'
    wert.nil?
  when 'object'
    wert.is_a?(Hash)
  when 'string'
    wert.is_a?(String)
  else
    false
  end
end

beispiele = {}
abschnitt = nil
json = nil
handbuch.each_line do |zeile|
  if zeile.start_with?('### ')
    abschnitt = zeile.delete_prefix('### ').strip
  elsif zeile.start_with?('## ')
    abschnitt = nil
  elsif json
    if zeile.start_with?('```')
      schema_name = beispiel_schemata.fetch(abschnitt)
      raise "Mehr als ein JSON-Beispiel unter «#{abschnitt}»" if beispiele.key?(abschnitt)

      wert = JSON.parse(json.join)
      fehler = schema_fehler(wert, schemas.fetch(schema_name), schemas, '$')
      raise "Handbuch-Beispiel «#{abschnitt}» verletzt #{schema_name}: #{fehler.join('; ')}" unless fehler.empty?

      beispiele[abschnitt] = true
      json = nil
    else
      json << zeile
    end
  elsif beispiel_schemata.key?(abschnitt) && zeile.match?(/^```json\s*$/)
    json = []
  end
end

fehlend = beispiel_schemata.keys - beispiele.keys
raise "JSON-Beispiele im Handbuch fehlen für: #{fehlend.join(', ')}" unless fehlend.empty?

fixtures = {}
{ 'dokumente' => 'WebseiteDokumentListe', 'suche' => 'WebseiteSuchergebnis', 'filter' => 'WebseiteFilter' }.each do |pfad, name|
  schema = schemas.fetch(name)
  fixtures[pfad] = schema.fetch('required').to_h do |feld|
    typ = schema.fetch('properties').fetch(feld).fetch('type')
    wert = { 'array' => [], 'integer' => 1, 'boolean' => false }.fetch(typ)
    [feld, wert]
  end
end
File.write(File.join(__dir__, 'vertrag.json'), JSON.generate(fixtures))
