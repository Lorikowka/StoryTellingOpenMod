import unittest

from verify_npc_cancel_positions import LABELS, samples, verify


class CancelPositionsTest(unittest.TestCase):
    def test_reads_marked_positions_in_order(self):
        points = [(4.5, -60.0, z) for z in (8.5, 11.0, 11.2, 11.2)]
        lines = []
        for label, (x, y, z) in zip(LABELS, points):
            lines.extend([f"[Server] NPC_CANCEL {label}", f"Route Guide has the following entity data: [{x}d, {y}d, {z}d]"])
        self.assertEqual(samples(lines), points)
        verify(points)
        with self.assertRaises(ValueError):
            samples(lines[:-1])

    def test_does_not_pass_for_a_stationary_or_teleported_npc(self):
        def points(*zs):
            return [(4.5, -60.0, z) for z in zs]
        for zs in [(9, 9, 9, 9), (9, 11, 26.5, 26.5), (9, 11, 11.2, 13)]:
            with self.subTest(zs=zs), self.assertRaises(ValueError):
                verify(points(*zs))


if __name__ == "__main__":
    unittest.main()
