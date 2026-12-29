'use strict';
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict');
const context=vm.createContext({});vm.runInContext(fs.readFileSync(path.join(__dirname,'render-stages.js'),'utf8')+'\nthis.validator=EriRenderStages.validate;',context);
const numbers={wallCount:2,wallNs:20,wallMaxNs:11,cpuCount:2,cpuNs:10,cpuMaxNs:6,gpuCount:1,gpuNs:4,gpuMaxNs:4};
const label='overlay_id:alias:sample';
const stages={scope:'sampled',gpuStatus:'CAPTURED_OPENGL_STAGE_TIMESTAMPS',sampledFrames:2,skippedFrames:0,unmatched:0,omittedLabels:0,probeWallNs:3,gpuQueries:null,rows:[{label,...numbers}]};
const old={side:'CLIENT',renderStages:structuredClone(stages)};context.validator(old);
stages.overlayAttribution={scope:'SAMPLED_OVERLAY_WINDOWS_GROUPED_BY_EXACT_ARCHIVE_CLASS_OR_EXPLICIT_DECLARED_NAMESPACE_NOT_CAUSAL',overlays:[{label,declaredNamespace:'alias',sourceClass:'test.Overlay',sourceKind:'OBSERVED_CLASS',origin:{status:'DECLARED_ARCHIVE_CLASS',modIds:['fixture']},group:'ARCHIVE:fixture'}],groups:[{group:'ARCHIVE:fixture',basis:'ARCHIVE',id:'fixture',labels:[label],...numbers}]};
const report={side:'CLIENT',renderStages:stages};context.validator(report);
let invalid=structuredClone(report);invalid.renderStages.overlayAttribution.groups[0].cpuNs++;assert.throws(()=>context.validator(invalid));
invalid=structuredClone(report);invalid.renderStages.overlayAttribution.overlays[0].origin.modIds=['wrong'];assert.throws(()=>context.validator(invalid));
invalid=structuredClone(report);invalid.renderStages.overlayAttribution.groups[0].labels.push(label);assert.throws(()=>context.validator(invalid));
const actual=process.argv[2];if(actual){let real=JSON.parse(fs.readFileSync(actual,'utf8'));context.validator(real);assert.ok(real.renderStages.overlayAttribution.groups.length);console.log('ERIPULSE_RENDER_OVERLAY_REAL_SCHEMA_PASS',real.renderStages.overlayAttribution.groups.length);}
console.log('ERIPULSE_RENDER_OVERLAY_UNIT_PASS');
