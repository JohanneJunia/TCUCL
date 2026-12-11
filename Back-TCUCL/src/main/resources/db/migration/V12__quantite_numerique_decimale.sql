-- Préserve les centimes des achats numériques ; les quantités physiques restent entières.
ALTER TABLE equipement_numerique ALTER COLUMN nombre TYPE double precision USING nombre::double precision;
