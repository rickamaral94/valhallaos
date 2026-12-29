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

CAPS=profile_plan.CEILINGS
def check(prof,batt,temp,charging,optin,sensor,minutes,hz,plan=0,step=0,hot=False):
    r=profile_plan.decide(prof,batt,temp,charging,sensor_ok=sensor,opt_in=optin,minutes=minutes,refresh_hz=hz,cpu_plan=plan,cpu_step=step,gpu_hot=hot)
    asked=_prof[prof]
    assert all(r[c]<=asked[c] for c in CAPS)  # nenhuma decisão sobe o teto pedido
    assert r['refresh_hz'] in _prof[r['effective']]['refresh_hz_options'] and r['reasons']
    if r['gpu_max_mhz']>680:
        assert prof=='ultra' and optin and sensor and batt>=20 and not hot
    if not sensor: assert all(r[c]<=_prof['balanced'][c] for c in CAPS)
    if step==2: assert all(r[c]<=_prof['eco'][c] for c in profile_plan.CPU)
    if step==1: assert all(r[c]<=_prof['balanced'][c] for c in profile_plan.CPU)
    if hot: assert r['gpu_max_mhz']<=550
    if not sensor or step or hot: assert r['fan_percent']==100
    return r

def mode_matrix():
    n=0; actions={}
    for args in itertools.product(profile_plan.ORDER,[0,5,10,39,40,41,80,100],range(-10,111,2),
        [False,True],[False,True],[False,True],[0,1,15,30],[None,40,60,120,165]):
        r=check(*args); n+=1; actions[r['action']]=actions.get(r['action'],0)+1
    return n,actions

def mode_fuzz(rng,iters=60000):
    for _ in range(iters):
        check(rng.choice(profile_plan.ORDER),rng.randint(0,100),rng.uniform(-20,120),rng.random()<.5,
              rng.random()<.5,rng.random()<.9,rng.choice([0,.5,5,15,60]),rng.choice([None,45,60,90,144]),
              rng.randrange(5),rng.randrange(3),rng.random()<.3)
    try: profile_plan.decide('nope',50,50); raise SystemExit('modo inválido aceito')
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
        lambda p:p.update(profile='ultra',refresh_hz=40),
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
    for term in ['Continuar jogando','Aplicativos','Preset verificado','Ultra Performance','Overlay','Turnip','120 Hz','data-view','pollPad','move(','showView','toggleOverlay']:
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
    print('mode_matrix',mode_matrix())
    print('mode_fuzz',mode_fuzz(rng))
    print('root_fuzz',root_fuzz(rng))
    print('preset_app_mutation',preset_app_mutation_fuzz(rng))
    print('frontend_nav_moves',frontend_checks(rng))
    print('STRESS_OK')
