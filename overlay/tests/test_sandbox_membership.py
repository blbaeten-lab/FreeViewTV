import ast
import json
import unittest
from pathlib import Path
from sandbox_membership import (SandboxConfig, SandboxClient, HttpFailure, configured,
                                hosted_destination, checkout_destination, offers, membership_text)

def catalog():
    return {"mode":"sandbox","offers":[
        {"plan":p,"offerId":i*64,"amountMinor":a,"currency":"USD","billingPeriod":d,
         "trialDays":0 if p=="LIFETIME" else 14,"autoRenew":p!="LIFETIME",
         "trialEligibility":"not_applicable" if p=="LIFETIME" else "provider_verified_new_customer_only"}
        for p,i,a,d in [("MONTHLY","a",199,"month"),("YEARLY","b",1499,"year"),("LIFETIME","c",3999,"once")]]}

class Response:
    def __init__(self, status, data, content_type="application/json"):
        self.status=status;self.data=data if isinstance(data,bytes) else json.dumps(data).encode();self.content_type=content_type
    def getheader(self,name,default=""):return self.content_type if name.lower()=="content-type" else default
    def read(self,size):return self.data[:size]

class FakeFactory:
    def __init__(self, responses):
        self.responses=list(responses);self.calls=[];self.closed=0;self.connections=[]
    def __call__(self, host, **kwargs):
        self.connections.append((host,kwargs));outer=self
        class Connection:
            def request(self,*args):outer.calls.append(args)
            def getresponse(self):return outer.responses.pop(0)
            def close(self):outer.closed+=1
        return Connection()

class SandboxMembershipTests(unittest.TestCase):
    cfg=SandboxConfig("https://account.example","https://checkout.example","https://portal.example")
    token="d"*64
    def test_default_off(self):
        self.assertIsNone(configured())
        for bad in ("","http://account.example","https://user@account.example","https://account.example:0","https://account.example/path","https://account.example?"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                SandboxConfig(bad,self.cfg.checkout,self.cfg.portal)
    def test_destinations(self):
        self.assertEqual(hosted_destination("https://checkout.example:443/pay?id=1",self.cfg.checkout),"https://checkout.example:443/pay?id=1")
        for bad in ("https://checkout.example.evil/pay","http://checkout.example","https://a@checkout.example","https://checkout.example:99","https://checkout.example/#","https://checkout.example/\\evil","https://checkout.example/ a","https://checkout.example:"):
            with self.subTest(bad=bad),self.assertRaises(ValueError):hosted_destination(bad,self.cfg.checkout)
    def test_stripe_test_checkout_fragment_exception(self):
        stripe="https://checkout.stripe.com"
        valid=stripe+"/c/pay/cs_test_ABC#opaque%2Ffragment"
        self.assertEqual(checkout_destination(valid,stripe),valid)
        with self.assertRaises(ValueError):hosted_destination(valid,stripe)
        with self.assertRaises(ValueError):checkout_destination(valid,self.cfg.checkout)
        for bad in (stripe+"/c/pay/cs_live_ABC#opaque",stripe+"/c/pay/cs_test_ABC",stripe+"/c/pay/cs_test_ABC#https://evil.example",stripe+"/c/pay/cs_test_ABC?query=bad#opaque",stripe+"/other#opaque",stripe+"/c/pay/cs_test_ABC#bad%XX","https://checkout.stripe.com.evil/c/pay/cs_test_ABC#opaque"):
            with self.assertRaises(ValueError):checkout_destination(bad,stripe)
    def test_catalog_and_explicit_terms(self):
        month,year,lifetime=offers(catalog())
        self.assertIn("14 days free, then $1.99 USD every month until canceled",month.description)
        self.assertIn("$14.99 USD every year",year.description)
        self.assertIn("$39.99 USD one-time payment; no trial",lifetime.description)
        self.assertEqual(month.request(True),{"plan":"MONTHLY","offerId":"a"*64,"acceptedTerms":True})
        for invalid in (False,1,None,"true"):
            with self.assertRaises(ValueError):month.request(invalid)
    def test_invalid_catalog(self):
        for key,value in (("amountMinor",True),("amountMinor",199.0),("amountMinor",0),("currency","EUR"),("trialDays",7),("autoRenew","true"),("trialEligibility","unverified"),("offerId","bad"),("plan","SUBSCRIPTION"),("billingPeriod","day")):
            payload=catalog();payload["offers"][0][key]=value
            with self.subTest(key=key,value=value),self.assertRaises(ValueError):offers(payload)
        payload=catalog();payload["mode"]="live"
        with self.assertRaises(ValueError):offers(payload)
        payload=catalog();payload["offers"][1]["offerId"]="a"*64
        with self.assertRaises(ValueError):offers(payload)
        payload=catalog();payload["offers"].pop()
        with self.assertRaises(ValueError):offers(payload)
    def test_membership_trial_and_paid_dates_distinct(self):
        row={"status":"TRIALING","phase":"TRIALING","active":True,"autoRenew":True,"trialStartedAt":10000,"trialEndsAt":10000+14*86400,"paidUntil":0}
        result=membership_text(row)
        self.assertIn("Scheduled trial end:",result);self.assertNotIn("Paid through:",result)
        self.assertIn("renewal enabled",result)
        self.assertIn("renewal canceled",membership_text(dict(row,status="TRIAL_CANCELED",autoRenew=False)))
        self.assertIn("not been confirmed",membership_text(dict(row,status="TRIAL_EXPIRED",active=False)))
        self.assertIn("ended early",membership_text(dict(row,status="TRIAL_ENDED",active=False)))
        self.assertIn("Paid through:",membership_text({"status":"CANCELED","active":True,"paidUntil":20000}))
        for patch in ({"active":False},{"trialEndsAt":1},{"paidUntil":10000},{"autoRenew":False}):
            with self.assertRaises(ValueError):membership_text(dict(row,**patch))
    def test_auth_and_checkout_contract(self):
        factory=FakeFactory([Response(200,{"token":self.token}),Response(200,catalog()),Response(200,catalog()),Response(200,{"url":"https://checkout.example/session"}),Response(200,{"status":"signed_out"})])
        client=SandboxClient(self.cfg,factory)
        token=client.login("test@example.test","test-password")
        month=client.catalog(token)[0]
        self.assertEqual(client.checkout(token,month,True),"https://checkout.example/session")
        client.logout(token)
        paths=[call[1] for call in factory.calls]
        self.assertEqual(paths,["/v1/login","/v1/checkout-offers","/v1/checkout-offers","/v1/checkout","/v1/logout"])
        self.assertEqual(json.loads(factory.calls[3][2]),month.request(True))
        self.assertNotIn("Authorization",factory.calls[0][3])
        self.assertTrue(all(call[3]["Authorization"]=="Bearer "+token for call in factory.calls[1:]))
        self.assertTrue(all(call[0]=="POST" for call in factory.calls))
        self.assertEqual(factory.closed,5)
        self.assertTrue(all(conn[0]=="account.example" and conn[1]["context"].check_hostname for conn in factory.connections))
    def test_reject_stale_offer_wrong_mode_no_consent(self):
        payload=catalog();payload["offers"][0]["amountMinor"]=200
        factory=FakeFactory([Response(200,payload)])
        client=SandboxClient(self.cfg,factory)
        with self.assertRaises(ValueError):client.checkout(self.token,offers(catalog())[0],False)
        self.assertEqual(len(factory.calls),0)
        with self.assertRaises(ValueError):client.checkout(self.token,offers(catalog())[0],True)
        self.assertEqual(len(factory.calls),1)
        factory=FakeFactory([Response(200,dict(catalog(),mode="live"))])
        with self.assertRaises(ValueError):SandboxClient(self.cfg,factory).manage(self.token)
        self.assertEqual(len(factory.calls),1)
    def test_manage_and_status_contract(self):
        factory=FakeFactory([Response(200,catalog()),Response(200,{"url":"https://portal.example/manage"}),Response(200,catalog()),Response(200,{"status":"LIFETIME","active":True})])
        client=SandboxClient(self.cfg,factory)
        self.assertEqual(client.manage(self.token),"https://portal.example/manage")
        self.assertEqual(factory.calls[1][1],"/v1/manage-billing")
        self.assertEqual(json.loads(factory.calls[1][2]),{})
        self.assertIn("LIFETIME",client.status(self.token))
        self.assertEqual(factory.calls[3][1],"/v1/membership")
        factory=FakeFactory([Response(200,catalog()),Response(200,{"url":"https://checkout.example/manage"})])
        with self.assertRaises(ValueError):SandboxClient(self.cfg,factory).manage(self.token)
    def test_no_unauthenticated_calls(self):
        factory=FakeFactory([]);client=SandboxClient(self.cfg,factory)
        for route in ("checkout-offers","checkout","membership","manage-billing","logout"):
            with self.assertRaises(ValueError):client.post(route,{})
        self.assertFalse(factory.calls)
    def test_no_redirects_or_malformed_responses(self):
        for response in (Response(302,{}),Response(200,{},content_type="text/html"),Response(200,b"x"*32769),Response(200,b'{"a":1,"a":2}'),Response(200,b"[]"),Response(200,b"\xff")):
            factory=FakeFactory([response])
            with self.subTest(status=response.status,data=response.data[:10]),self.assertRaises((ValueError,HttpFailure)):
                SandboxClient(self.cfg,factory).catalog(self.token)
            self.assertEqual(len(factory.calls),1)
            self.assertEqual(factory.closed,1)
    def test_ui_source_wiring_and_syntax(self):
        base=Path(__file__).resolve().parents[1]
        for name in ("main.py","sandbox_membership.py","sandbox_membership_ui.py"):
            ast.parse((base/name).read_text())
        text=(base/"main.py").read_text()
        self.assertIn("elif name=='Account & License':",text)
        self.assertIn("if sandbox is None:note",text)
        ui=(base/"sandbox_membership_ui.py").read_text()
        self.assertIn("consent.setChecked(False)",ui)
        self.assertIn("group.buttonToggled.connect(selection_changed)",ui)
        self.assertIn("validator(bytes(qt_url.toEncoded()).decode",ui)

if __name__=="__main__":unittest.main()
