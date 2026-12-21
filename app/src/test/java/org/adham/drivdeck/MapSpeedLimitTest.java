package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;

/** Reading speed limits from OpenStreetMap answers, checked without a phone or a network. */
public final class MapSpeedLimitTest {

    private static final double LAT = 30.0489;
    private static final double LON = 31.2316;

    @Test
    public void a_plain_number_with_or_without_its_unit_is_kmh() {
        assertEquals(50, MapSpeedLimit.parseMaxspeed("50"));
        assertEquals(60, MapSpeedLimit.parseMaxspeed("60 km/h"));
        assertEquals(60, MapSpeedLimit.parseMaxspeed("60km/h"));
        assertEquals(80, MapSpeedLimit.parseMaxspeed(" 80 "));
        assertEquals(100, MapSpeedLimit.parseMaxspeed("100"));
    }

    @Test
    public void miles_an_hour_are_converted() {
        assertEquals(32, MapSpeedLimit.parseMaxspeed("20 mph"));
        assertEquals(48, MapSpeedLimit.parseMaxspeed("30 mph"));
        assertEquals(113, MapSpeedLimit.parseMaxspeed("70 mph"));
    }

    @Test
    public void the_first_of_several_values_counts() {
        assertEquals(50, MapSpeedLimit.parseMaxspeed("50; 70"));
        assertEquals(50, MapSpeedLimit.parseMaxspeed("50;70"));
    }

    @Test
    public void words_and_codes_are_not_a_sign() {
        assertEquals(0, MapSpeedLimit.parseMaxspeed(null));
        assertEquals(0, MapSpeedLimit.parseMaxspeed(""));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("none"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("signals"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("walk"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("variable"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("EG:urban"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("default"));
    }

    @Test
    public void a_number_outside_a_road_range_is_no_limit() {
        assertEquals(0, MapSpeedLimit.parseMaxspeed("5"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("0"));
        assertEquals(0, MapSpeedLimit.parseMaxspeed("400"));
        assertEquals(250, MapSpeedLimit.parseMaxspeed("250"));
    }

    @Test
    public void a_step_of_a_few_hundred_metres_is_measured_correctly() {
        double moved = MapSpeedLimit.distanceMeters(30.0, 31.0, 30.0025, 31.0);
        assertEquals(276.35, moved, 0.5);
        assertEquals(0.0, MapSpeedLimit.distanceMeters(30.0, 31.0, 30.0, 31.0), 0.001);
    }

    @Test
    public void the_distance_to_a_road_is_the_distance_to_its_line_not_its_ends() {
        // A road running east-west 20 m north of the point, much longer than it is wide.
        double north = 20.0 / 110540.0;
        double distance = MapSpeedLimit.distanceToSegmentMeters(LAT, LON,
                LAT + north, LON - 0.001, LAT + north, LON + 0.001);
        assertEquals(20.0, distance, 0.5);
        // Past the end of the road the nearest point is the end itself.
        double beyond = MapSpeedLimit.distanceToSegmentMeters(LAT, LON + 0.002,
                LAT, LON - 0.001, LAT, LON);
        assertTrue("the end of the segment is about 190 m east of the point", beyond > 150);
        assertTrue(beyond < 230);
    }

    @Test
    public void a_query_asks_for_drivable_roads_around_the_point() {
        String query = MapSpeedLimit.overpassQuery(LAT, LON);
        assertTrue(query.contains("around:35,30.048900,31.231600"));
        assertTrue(query.contains("\"highway\"~\"^("));
        assertTrue(query.contains("out tags geom"));
        assertTrue("no decimal comma in a query", !query.contains("30,0489"));
    }

    @Test
    public void the_osm_box_is_tiny_and_ordered_west_south_east_north() {
        String[] parts = MapSpeedLimit.bbox(LAT, LON).split(",");
        assertEquals(4, parts.length);
        double west = Double.parseDouble(parts[0]);
        double south = Double.parseDouble(parts[1]);
        double east = Double.parseDouble(parts[2]);
        double north = Double.parseDouble(parts[3]);
        assertTrue(west < LON && LON < east);
        assertTrue(south < LAT && LAT < north);
        assertTrue("half height is about 67 m", Math.abs(north - LAT - 0.0006) < 1e-9);
    }

    private static final String OVERPASS_ANSWER = "{"
            + "\"version\":0.6,\"elements\":["
            // A footway right under the point: not a road a car drives on.
            + "{\"type\":\"way\",\"id\":1,\"tags\":{\"highway\":\"footway\",\"maxspeed\":\"20\"},"
            + "\"geometry\":[{\"lat\":30.0489,\"lon\":31.2315},{\"lat\":30.0489,\"lon\":31.2317}]},"
            // The trunk under the point, 60 km/h.
            + "{\"type\":\"way\",\"id\":2,\"tags\":{\"highway\":\"trunk\",\"maxspeed\":\"60\"},"
            + "\"geometry\":[{\"lat\":30.0490,\"lon\":31.2310},{\"lat\":30.0489,\"lon\":31.2322}]},"
            // A parallel road 25 m further away with a different limit.
            + "{\"type\":\"way\",\"id\":3,\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"80\"},"
            + "\"geometry\":[{\"lat\":30.04913,\"lon\":31.2310},{\"lat\":30.04913,\"lon\":31.2322}]}"
            + "]}";

    @Test
    public void the_nearest_drivable_road_decides_and_footways_are_ignored() throws IOException {
        assertEquals(60, MapSpeedLimit.nearestLimitFromOverpass(OVERPASS_ANSWER, LAT, LON));
    }

    @Test
    public void a_nearer_road_without_a_limit_does_not_borrow_the_next_roads() throws IOException {
        String json = "{\"elements\":["
                + "{\"type\":\"way\",\"tags\":{\"highway\":\"service\"},"
                + "\"geometry\":[{\"lat\":30.0489,\"lon\":31.2310},{\"lat\":30.0489,\"lon\":31.2322}]},"
                + "{\"type\":\"way\",\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"80\"},"
                + "\"geometry\":[{\"lat\":30.0491,\"lon\":31.2310},{\"lat\":30.0491,\"lon\":31.2322}]}"
                + "]}";
        assertEquals(0, MapSpeedLimit.nearestLimitFromOverpass(json, LAT, LON));
    }

    @Test
    public void a_road_farther_than_the_search_radius_is_not_ours() throws IOException {
        // 50 m north of the point, outside the 35 m radius.
        double north = 50.0 / 110540.0;
        String json = "{\"elements\":["
                + "{\"type\":\"way\",\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"80\"},"
                + "\"geometry\":[{\"lat\":" + (LAT + north) + ",\"lon\":31.2310},"
                + "{\"lat\":" + (LAT + north) + ",\"lon\":31.2322}]}"
                + "]}";
        assertEquals(0, MapSpeedLimit.nearestLimitFromOverpass(json, LAT, LON));
    }

    @Test
    public void an_overpass_error_page_is_a_failed_lookup_not_an_empty_answer() {
        try {
            MapSpeedLimit.nearestLimitFromOverpass(
                    "{\"remark\":\"runtime error: Query timed out\",\"elements\":[]}", LAT, LON);
            fail("an error remark must not pass for a street without a limit");
        } catch (IOException expected) {
        }
        try {
            MapSpeedLimit.nearestLimitFromOverpass("<html>502 Bad Gateway</html>", LAT, LON);
            fail("html must not pass for an answer");
        } catch (IOException expected) {
        }
    }

    private static final String OSM_MAP_ANSWER = "{"
            + "\"version\":\"0.6\",\"elements\":["
            + "{\"type\":\"node\",\"id\":10,\"lat\":30.0490,\"lon\":31.2310},"
            + "{\"type\":\"node\",\"id\":11,\"lat\":30.0489,\"lon\":31.2322},"
            + "{\"type\":\"node\",\"id\":12,\"lat\":30.0489,\"lon\":31.2310},"
            + "{\"type\":\"node\",\"id\":13,\"lat\":30.0489,\"lon\":31.2322},"
            + "{\"type\":\"node\",\"id\":20,\"lat\":30.04913,\"lon\":31.2310},"
            + "{\"type\":\"node\",\"id\":21,\"lat\":30.04913,\"lon\":31.2322},"
            // Ids are sorted before the ways, like the API does.
            + "{\"type\":\"way\",\"id\":100,\"nodes\":[10,11],\"tags\":{\"highway\":\"trunk\",\"maxspeed\":\"60\"}},"
            + "{\"type\":\"way\",\"id\":101,\"nodes\":[12,13],\"tags\":{\"highway\":\"footway\",\"maxspeed\":\"20\"}},"
            + "{\"type\":\"way\",\"id\":102,\"nodes\":[20,21],\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"80\"}}"
            + "]}";

    @Test
    public void the_osm_map_answer_gives_the_same_choice() throws IOException {
        assertEquals(60, MapSpeedLimit.nearestLimitFromOsmMap(OSM_MAP_ANSWER, LAT, LON));
    }

    @Test
    public void an_osm_way_whose_nodes_are_missing_is_skipped() throws IOException {
        String json = "{\"elements\":["
                + "{\"type\":\"way\",\"id\":1,\"nodes\":[99,98],\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"80\"}},"
                + "{\"type\":\"way\",\"id\":2,\"nodes\":[12,13],\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"50\"}},"
                + "{\"type\":\"node\",\"id\":12,\"lat\":30.0489,\"lon\":31.2310},"
                + "{\"type\":\"node\",\"id\":13,\"lat\":30.0489,\"lon\":31.2322}"
                + "]}";
        assertEquals(50, MapSpeedLimit.nearestLimitFromOsmMap(json, LAT, LON));
    }

    @Test
    public void an_osm_error_body_is_a_failed_lookup() {
        try {
            MapSpeedLimit.nearestLimitFromOsmMap("<html>504 Gateway Time-out</html>", LAT, LON);
            fail("html must not pass for an answer");
        } catch (IOException expected) {
        }
    }
}
