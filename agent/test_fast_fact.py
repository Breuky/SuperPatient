import json
import unittest
from unittest.mock import Mock
from agent import _fast_answer, run_agent
from tools import ToolBox
from unittest.mock import patch


class FastFactTest(unittest.TestCase):
    def test_failure_is_not_an_empty_history(self):
        for payload in [{"error": "timeout"}, {}, {"total": 1, "records": []}]:
            box = Mock(trace=[])
            box.call.return_value = json.dumps(payload)
            for kind in ["count", "last_date", "last_hospital"]:
                self.assertIn("无法读取", _fast_answer(kind, box)["summary"])

    def test_numeric_fact_cites_only_the_returned_records(self):
        with patch.object(ToolBox, "_get", return_value={
                "total": 8, "rows": [{"id": 45, "examDate": "2025-01-01T09:00"}]}):
            events = []
            result = run_agent("", "http://unused", "", None, "我一共查过几次检查？", progress=events.append)
            self.assertEqual({45: "2025-01-01"}, result["sources"])
            self.assertIn("8 次", result["summary"])
            self.assertTrue(events)

    def test_empty_history(self):
        box = Mock(trace=[])
        box.call.return_value = '{"total":0,"records":[]}'
        self.assertIn("0 次", _fast_answer("count", box)["summary"])
