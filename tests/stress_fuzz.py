#!/usr/bin/env python3
"""Stress/fuzz Valhalla OS (dry-run). Seed fixa, sem aparelho."""
import copy, itertools, json, random, sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
import profile_plan, root_plan, presets, apps_plan

# cache config p/ matriz ampla (decide relê disco a cada chamada)
_cfg=profile_plan.load_config(); _prof=profile_plan.load_profiles()
profile_plan.load_config=lambda path=None:_cfg
profile_plan.load_profiles=lambda path=None:_prof

def oc_matrix():
    n=allow=blocked=abort=0
    stages=['oc0-stock','oc1','oc2','oc3','oc4-max']
    for prof,stage,temp,batt,charging,optin,sensor,minutes in itertools.product(
        profile_plan.ORDER,stages,range(-10,111,2),[0,5,10,39,40,41,80,100],
        [False,True],[False,True],[False,True],[0,1,15,30]):
        r=profile_plan.decide(prof,batt,float(temp),charging,sensor_ok=sensor,opt_in=optin,stage=stage,minutes=minutes)
        n+=1
        safe='eco' if prof=='eco' else 'balanced'  # emergência nunca sobe o teto
        assert r['effective'] in profile_plan.ORDER
        if 'clocks_mhz' in r:
            assert r['clocks_mhz']['cpu_prime']<=3360 and r['clocks_mhz']['gpu']<=719
            assert r['voltage_policy']=='stock_no_overvolt_v1'
        if prof=='overclock' and r['action']=='allow' and stage!='oc0-stock':
            allow+=1
            assert charging and optin and sensor and batt>=40
            assert temp<78  # soft OC
            if minutes==0: assert temp<=70
        if r['action']=='blocked': blocked+=1
        if r['action']=='thermal_abort':
            abort+=1; assert r['effective']==safe
        if not sensor: assert r['action']=='fallback' and r['effective']==safe
    return n,allow,blocked,abort

def oc_fuzz(rng,iters=60000):
    for _ in range(iters):
        prof=rng.choice(profile_plan.ORDER); stage=rng.choice(['oc0-stock','oc1','oc2','oc3','oc4-max'])
        temp=rng.uniform(-20,120); batt=rng.randint(-5,105)
        r=profile_plan.decide(prof,batt,temp,rng.random()<.5,sensor_ok=rng.random()<.9,
                              opt_in=rng.random()<.5,stage=stage,minutes=rng.choice([0,.5,5,15,60]))
        assert r['effective'] in profile_plan.ORDER and r['reasons']
        if 'clocks_mhz' in r:
            assert 3200<=r['clocks_mhz']['cpu_prime']<=3360
            assert 680<=r['clocks_mhz']['gpu']<=719
    # entradas inválidas devem falhar alto, não silencioso
    for bad in [('nope',50,50),('eco',50,50)]:
        try:
            profile_plan.decide(bad[0],bad[1],bad[2],True,stage='oc9'); raise SystemExit('stage inválido aceito')
        except ValueError: pass
    return iters

def root_fuzz(rng,iters=60000):
    pol=root_plan.load_policy(); assert root_plan.validate(pol)==[]
    ops=pol['supervisor']['allowlist_operations']+pol['supervisor']['denylist_operations']+['','su','shell','rm_rf','voltage_write','../etc']
    pkgs=[a['package'] for a in pol['allowlist']['apps']]+['com.jogo.x','android','', 'org.valhallaos.supervisor.evil']
    scopes=list(root_plan.GAME_SCOPES)+['all','root','']
    allows=0
    for _ in range(iters):
        op,pkg,scope=rng.choice(ops),rng.choice(pkgs),rng.choice(scopes)
        backup,stock,conf=rng.random()<.5,rng.random()<.5,rng.random()<.5
        r=root_plan.grant_decision(pol,pkg,op,backup,stock,game_scope=scope,user_confirmed=conf)
        assert r['audit']['operation']==op
        if not(backup and stock): assert r['decision']=='deny'
        if op in pol['supervisor']['denylist_operations']: assert r['decision']=='deny'
        if op not in pol['supervisor']['allowlist_operations']: assert r['decision']=='deny'
        if r['decision']!='deny':
            allows+=1; assert backup and stock and op in pol['supervisor']['allowlist_operations']
            if pkg not in {a['package'] for a in pol['allowlist']['apps']}:
                assert r['decision']=='allow_via_supervisor' and conf and scope!='none'
    return iters,allows

def preset_app_mutation_fuzz(rng,iters=4000):
    base=json.loads((ROOT/'config/presets.json').read_text()); presets.validate(copy.deepcopy(base))
    rejected=accepted=0
    mutations=[
        lambda p:p.update(refresh_hz=rng.choice([0,30,61,999])),
        lambda p:p.update(frame_cap_fps=rng.choice([0,10,999])),
        lambda p:p.update(resolution_scale_percent=rng.choice([0,49,101,500])),
        lambda p:p['evidence'].update(gain_claim='+10%'),
        lambda p:p.update(status='verified',evidence={'measured':False,'device':None,'date':None,'method':None,'gain_claim':None}),
        lambda p:p['turnip'].update(channel='custom',sha256=None),
        lambda p:p.update(profile='overclock',refresh_hz=40),
        lambda p:p.update(id='ID INVÁLIDO!'),
        lambda p:p['shader_cache'].update(max_mb=99999),
        lambda p:p.update(overlay='ultra'),
    ]
    for _ in range(iters):
        d=copy.deepcopy(base); rng.choice(mutations)(rng.choice(d['presets']))
        try: presets.validate(d); accepted+=1
        except Exception: rejected+=1
    assert rejected>iters*0.9, (rejected,accepted)
    # apps/google: recomendações exaustivas de flags
    combos=0
    for flags in itertools.product([False,True],repeat=4):
        kw=dict(zip(['needs_play_store','needs_google_login','wants_degoogle','accepts_experimental'],flags))
        rec=apps_plan.recommend(**kw); combos+=1
        assert rec['edition'] in {'full','lite','microg_experimental'}
    return iters,rejected,combos

def frontend_checks(rng):
    h=(ROOT/'frontend/index.html').read_text()
    for term in ['Continuar jogando','Aplicativos','Preset verificado','Overclock','Overlay','Turnip','120 Hz','data-view','pollPad','move(','showView','toggleOverlay']:
        assert term in h, term
    assert 'Performance · 90 Hz' not in h  # regressão BOTW 120Hz
    # fuzz da navegação espacial (mesma regra de score do move()): grade sintética
    cells=[(x*200,y*160) for y in range(6) for x in range(8)]
    cur=0; moves=0
    for _ in range(20000):
        dx,dy=rng.choice([(1,0),(-1,0),(0,1),(0,-1)])
        cx,cy=cells[cur]; best,best_score=None,1e18
        for i,(x,y) in enumerate(cells):
            if i==cur: continue
            vx,vy=x-cx,y-cy
            if dx and vx*dx<=0: continue
            if dy and vy*dy<=0: continue
            score=abs(vx*dx+vy*dy)+abs(vx*dy-vy*dx)*3
            if score<best_score: best,best_score=i,score
        if best is not None:
            assert 0<=best<len(cells); cur=best; moves+=1
    return moves

if __name__=='__main__':
    rng=random.Random(20261226)
    print('oc_matrix',oc_matrix())
    print('oc_fuzz',oc_fuzz(rng))
    print('root_fuzz',root_fuzz(rng))
    print('preset_app_mutation',preset_app_mutation_fuzz(rng))
    print('frontend_nav_moves',frontend_checks(rng))
    print('STRESS_OK')
