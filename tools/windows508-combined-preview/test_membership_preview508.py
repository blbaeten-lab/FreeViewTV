import unittest
from membership_preview508 import offers, plan_text, readiness, describe, FIXTURES

def quote(plan, identifier):
    return dict(plan=plan,offerId=identifier*64,amountMinor=123,currency='USD',
                billingPeriod={'MONTHLY':'month','YEARLY':'year','LIFETIME':'once'}[plan],
                trialDays=0 if plan=='LIFETIME' else 14,autoRenew=plan!='LIFETIME',
                trialEligibility='not_applicable' if plan=='LIFETIME' else 'provider_verified_new_customer_only')

class MembershipPreview508(unittest.TestCase):
    def setUp(self):
        self.catalog={'mode':'sandbox','offers':[quote('MONTHLY','a'),quote('YEARLY','b'),quote('LIFETIME','c')]}
    def test_contract_exact_quote_and_consent_never_purchase(self):
        self.assertEqual(len(offers(self.catalog)),3)
        self.assertTrue(readiness(self.catalog,'YEARLY','b'*64,True)['testTermsValid'])
        for c,p,q,a in ((self.catalog,'MONTHLY','b'*64,True),(self.catalog,'MONTHLY','a'*64,False),
                        (self.catalog,'MONTHLY','a'*64,'true'),({**self.catalog,'mode':'live'},'MONTHLY','a'*64,True),
                        (None,'MONTHLY','a'*64,True),(self.catalog,'FREE','a'*64,True)):
            self.assertFalse(readiness(c,p,q,a)['testTermsValid'])
            self.assertFalse(readiness(c,p,q,a)['checkoutEnabled'])
            self.assertFalse(readiness(c,p,q,a)['grantAccess'])
        self.assertFalse(readiness(self.catalog,'YEARLY','b'*64,True)['checkoutEnabled'])
        self.assertIn('14 days',plan_text('MONTHLY'));self.assertIn('every year',plan_text('YEARLY'))
        self.assertIn('no trial or automatic renewal',plan_text('LIFETIME'))
    def test_malformed_offers_fail_closed(self):
        for patch in ({'currency':'EUR'},{'amountMinor':1.2},{'amountMinor':True},{'amountMinor':0},{'amountMinor':100000001},
                      {'trialDays':7},{'trialDays':True},{'autoRenew':False},{'offerId':'bogus'},{'billingPeriod':'year'},
                      {'trialEligibility':'anyone'},{'plan':'FREE'}):
            with self.subTest(patch=patch),self.assertRaises(ValueError):
                offers({'mode':'sandbox','offers':[{**self.catalog['offers'][0],**patch},*self.catalog['offers'][1:]]})
        for bad in (self.catalog['offers'][:2],[self.catalog['offers'][0],self.catalog['offers'][0],self.catalog['offers'][2]],
                    [self.catalog['offers'][0],{**self.catalog['offers'][1],'offerId':'a'*64},self.catalog['offers'][2]]):
            with self.assertRaises(ValueError):offers({'mode':'sandbox','offers':bad})
    def test_provider_trial_vs_paid_and_invalid_snapshots(self):
        self.assertEqual(len(FIXTURES),12)
        for scenario in FIXTURES.values():
            self.assertFalse(describe(scenario).grants_enabled)
        trial=describe(FIXTURES['Trial active']);self.assertEqual(trial.status,'TRIALING');self.assertIn('2030-01-15',trial.trial);self.assertEqual(trial.paid,'')
        canceled=describe(FIXTURES['Trial renewal canceled']);self.assertIn('renewal canceled',canceled.summary);self.assertIn('trial end',canceled.trial)
        self.assertEqual(describe(FIXTURES['Trial expired']).status,'TRIAL_EXPIRED')
        self.assertIn('ended early',describe(FIXTURES['Trial ended early']).summary)
        paid=describe(FIXTURES['Paid renewal canceled']);self.assertIn('paid-through',paid.paid);self.assertEqual(paid.trial,'')
        self.assertEqual(describe(FIXTURES['Lifetime membership']).paid,'')
        t=dict(FIXTURES['Trial active'])
        for p in ({'active':False},{'trialEndsAt':t['trialEndsAt']-1},{'paidUntil':1},{'autoRenew':False},
                  {'phase':'PAID'},{'kind':'LIFETIME'},{'trialStartedAt':'1893456000'}):
            self.assertEqual(describe({**t,**p}).status,'UNAVAILABLE')
        self.assertEqual(describe({**FIXTURES['Trial renewal canceled'],'autoRenew':True}).status,'UNAVAILABLE')
        self.assertEqual(describe({**FIXTURES['Trial expired'],'active':True}).status,'UNAVAILABLE')
        self.assertEqual(describe({**FIXTURES['Paid subscription'],'paidUntil':-1}).status,'UNAVAILABLE')
        self.assertEqual(describe({**FIXTURES['Lifetime membership'],'paidUntil':123}).status,'UNAVAILABLE')
        self.assertEqual(describe(None).status,'UNAVAILABLE')
    def test_offline_wiring_and_no_transport(self):
        from pathlib import Path
        root=Path(__file__).resolve().parent.parent
        source=(root/'main.py').read_text(encoding='utf-8')
        self.assertIn("action(layout,'Third-party notices',self.third_party_notices,False);action(layout,'Membership preview',self.membership_preview,False);",source)
        ui=(root/'membership_preview_ui508.py').read_text(encoding='utf-8')
        for forbidden in ('QDesktopServices','QLineEdit','HttpClient','http.client','requests','socket','QSettings','StoreKit'):
            self.assertNotIn(forbidden,ui)
        self.assertNotIn('sandbox_membership',ui)

if __name__=='__main__': unittest.main()
