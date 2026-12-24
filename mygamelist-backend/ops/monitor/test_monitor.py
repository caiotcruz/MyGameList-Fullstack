import json
import unittest
import tempfile
from pathlib import Path
from collector import difference,parse,backup_status,GROUPS
from history import History, DAY


class Monitoring(unittest.TestCase):
    def setUp(self):
        self.history=History(':memory:')
        self.addCleanup(self.history.db.close)
        self.states=dict.fromkeys(GROUPS,'OK')

    def test_isolated_errors_and_resets(self):
        scrape='''process_start_time_seconds 100
http_server_requests_seconds_count{status="503",uri="/actuator/health/broker"} 5
http_server_requests_seconds_count{status="200",uri="/readyz"} 99
http_server_requests_seconds_count{status="500",uri="/games/private-user",error="private-error"} 2
http_server_requests_seconds_sum{status="500",uri="/games/private-user",error="private-error"} 0.45
http_server_requests_seconds_count{status="429",uri="/users/42"} 1
mgl_mail_delivery_total{result="sent"} 20
mgl_mail_delivery_total{result="retry"} 1
'''
        old=parse('process_start_time_seconds 100')
        counters=difference(old,parse(scrape))
        self.assertEqual(counters['requests'],3)
        self.assertEqual(counters['errors'],2)
        self.assertEqual(counters['error:500 · Catálogo'],2)
        self.assertEqual(counters['limited'],1)
        self.assertEqual(counters['mail'],1)
        self.assertNotIn('private',json.dumps(counters))
        self.assertIsNone(difference(old,parse(scrape.replace('seconds 100','seconds 300'))))
        self.assertRaises(ValueError,parse,'no data')

    def test_confirm_and_close_only_once(self):
        self.states['api']='HTTP 503'
        for t,count in [(0,0),(20,1),(40,1)]:
            view=self.history.record(1000+t,self.states,None,None)
            self.assertEqual(len(view['events']),count)
        self.states['api']='OK'
        view=self.history.record(1060,self.states,35,{})
        self.assertEqual(view['events'][0]['end'],1060)
        self.assertEqual(view['history'][-1],[4,1])
        self.assertEqual(self.history.record(1060+15*DAY,self.states,15,{})['events'],[])

    def test_gaps_are_not_availability_and_missing_metrics_are_not_success(self):
        self.history.record(1000,self.states,30,{'errors':1})
        view=self.history.record(3000,self.states,40,None)
        self.assertEqual(sum(x for x,y in view['history']),2)
        self.assertIsNone(view['events'][0]['end'])
        self.assertIsNone(view['metrics'])
        self.assertEqual(self.history.record(3020,self.states,40,{})['events'][0]['end'],3020)

    def test_stale_backup(self):
        with tempfile.TemporaryDirectory() as temp:
            folder=Path(temp)
            self.assertEqual(backup_status(folder,1),'Desativado')
            (folder/'enabled').touch()
            (folder/'copies').mkdir()
            (folder/'copies/status.json').write_text('{"at":1,"ok":true}')
            self.assertEqual(backup_status(folder,30),'OK')
            self.assertEqual(backup_status(folder,100000),'Atrasado')


if __name__=='__main__':
    unittest.main()
