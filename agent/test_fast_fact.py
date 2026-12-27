import json
import unittest
from unittest.mock import Mock
from agent import _fast_answer


class FastFactTest(unittest.TestCase):
    def test_failure_is_not_an_empty_history(self):
        for payload in [{"error": "timeout"}, {}, {"total": 1, "records": []}]:
            box = Mock(trace=[])
            box.call.return_value = json.dumps(payload)
            for kind in ["count", "last_date", "last_hospital"]:
                self.assertIn("无法读取", _fast_answer(kind, box)["summary"])

    def test_empty_history(self):
        box = Mock(trace=[])
        box.call.return_value = '{"total":0,"records":[]}'
        self.assertIn("0 次", _fast_answer("count", box)["summary"])
