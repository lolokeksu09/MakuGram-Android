import os
from pathlib import Path
import subprocess
import sys
import tempfile
import textwrap
import unittest

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'scripts'))
import login097


class Delivery(unittest.TestCase):
    def config(self, apk=False, sealed=False, acceptance=False, emulator=False, preview=False, leg="normal", android17=False):
        workflow=(ROOT/'.github/workflows/android-debug.yml').read_text()
        block=workflow.split('      - name: Check configuration availability',1)[1]
        script=textwrap.dedent(block.split('        run: |\n',1)[1].split('      - name:',1)[0])
        with tempfile.TemporaryDirectory() as d:
            output=Path(d)/'outputs'
            result=subprocess.run(['bash','-c',script],text=True,capture_output=True,env={
                'GITHUB_EVENT_NAME':'push','GITHUB_REF':'refs/heads/port/026-forward-without-author',
                'GITHUB_OUTPUT':str(output),'PORT_APK':str(apk).lower(),'PORT_HANDOFF':str(sealed).lower(),
                'PORT_EMULATOR':str(emulator).lower(),'PORT_ACCEPTANCE':str(acceptance).lower(),
                'PORT_PREVIEW':str(preview).lower(),'PORT_LEG':leg,'PORT_ANDROID17_ONLY':str(android17).lower()})
            return result.returncode,dict(l.split('=',1) for l in output.read_text().splitlines())

    def test_android17_only_isolated_from_owner_build(self):
        rc, lab = self.config(apk=True, preview=True, android17=True, leg='emulator')
        self.assertEqual((rc,lab), (0,dict(upload='false',mode='emulator-test',abi='x86_64',
                          compile_only='false',preview='true',android17_only='true')))
        self.assertNotEqual(self.config(android17=True,leg='emulator')[0],0)
        self.assertNotIn('android17_only', self.config(apk=True, preview=True)[1])

    def test_isolated_download(self):
        rc,out=self.config(apk=True)
        self.assertEqual((rc,out),(0,dict(upload='false',mode='personal-test',compile_only='false',direct_apk='true')))
        self.assertNotEqual(self.config(True,True)[0],0)
        for args in ({},{'sealed':True},{'acceptance':True}):
            rc,out=self.config(**args)
            self.assertEqual(rc,0)
            self.assertNotIn('direct_apk',out)
        self.assertEqual(self.config(sealed=True)[1]['sealed_upload'],'true')

    def test_upload_scope(self):
        wf=(ROOT/'.github/workflows/android-debug.yml').read_text()
        title='      - name: Upload single verified ARM64 APK'
        self.assertLess(wf.index('python3 scripts/verify_candidate.py'),wf.index(title))
        step=wf.split(title)[1].split('      - name:',1)[0]
        self.assertIn("steps.config.outputs.mode == 'personal-test'",step)
        self.assertIn("steps.config.outputs.direct_apk == 'true'",step)
        self.assertIn('archive: false',step)
        self.assertIn('path: candidate/VentryGram-Android-debug.apk\n',step)
        self.assertNotIn('secrets.',step)

    def test_paired_jobs_have_distinct_delivery_permissions(self):
        wf=(ROOT/'.github/workflows/android-debug.yml').read_text()
        self.assertIn('["emulator","normal"]',wf)
        opts=dict(apk=True,emulator=True,preview=True)
        rc,first=self.config(**opts,leg='emulator')
        self.assertEqual((rc,first),(0,dict(upload='false',mode='emulator-test',abi='x86_64',
                                         compile_only='false',preview='true')))
        rc,second=self.config(**opts)
        self.assertEqual((rc,second),(0,dict(upload='false',mode='personal-test',compile_only='false',
                                          direct_apk='true',preview='true')))
        self.assertNotEqual(self.config(**opts,sealed=True)[0],0)
        for case in [dict(preview=True),dict(sealed=True,preview=True),dict(acceptance=True,preview=True)]:
            self.assertNotIn('preview',self.config(**case)[1])
        step=wf.split('      - name: Upload verified Preview APK',1)[1].split('      - ',1)[0]
        for guard in ("steps.config.outputs.mode == 'personal-test'","steps.config.outputs.preview == 'true'",
                      "steps.config.outputs.direct_apk == 'true'","steps.config.outputs.upload == 'false'",
                      "archive: false","path: preview/VentryGram-Preview.apk"):
            self.assertIn(guard,step)

    def test_public_build_names(self):
        wf = (ROOT / '.github/workflows/android-debug.yml').read_text()
        self.assertIn("name: ventrygram-android-", wf)
        self.assertIn("name: ventrygram-handset-encrypted-", wf)
        self.assertIn("path: preview/VentryGram-Preview.apk", wf)
        self.assertEqual(wf.count("'[ventry-preview]'"), 2)
        self.assertIn('[ventry-preview]', (ROOT / 'docs/BUILD.md').read_text())

    def test_login_hooks_fail_closed(self):
        with self.assertRaises(ValueError):
            login097.login('not the expected screen')
        app=login097.app('        // AndroidUtilities must be initialized before FileLog')
        self.assertIn('LoginHelp.initialize(applicationContext)',app)
        with self.assertRaises(ValueError):
            login097.app(app+app)


if __name__=='__main__':unittest.main()
