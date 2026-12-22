// Tests when the path preview sends its data again.
package dev.satyrn.spiders.net;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PathDebugSyncTest {
	/** A player that starts to track a spider later gets the data at the next refresh. */
	@Test
	void unchangedPathIsSentAgainAtTheRefresh() {
		assertTrue(PathDebugSync.due(true, 7));
		assertFalse(PathDebugSync.due(false, 7));
		assertTrue(PathDebugSync.due(false, 40));
	}
}
