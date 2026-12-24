// Tap spots on the body pictures: [part, x%, y%, tag side]. Positions come from the 3D model, nudged by hand where labels crowd.
window.SPOTS = {
 front: {
  organs: [['brain',50,6.5,'L'],['eyes',53.4,10.1,'R'],['windpipe',50,18.5,'R'],['lungs',40,25,'L'],['heart',53,25.5,'R'],['liver',42,31.5,'L'],['stomach',57,32,'R'],['small-intestine',52,41,'R'],['large-intestine',37,43,'L'],['bladder',50,51,'R']],
  bones: [['skull',50,8,'R'],['collarbone',59.2,19.9,'R'],['ribs',41,27.7,'L'],['pelvis',50,45,'R'],['femur',61.1,60,'R'],['kneecap',40.3,71.9,'L']],
  muscles: [['shoulder-muscles',31.5,23.2,'L'],['chest-muscles',62,26,'R'],['upper-arm',28,31,'L'],['abdominals',50,38,'R'],['quadriceps',39.2,60.6,'L']],
  skin: [['skin',50,36,'R']]
 },
 back: {
  organs: [['brain',50,6.5,'R'],['spinal-cord',50,16,'R'],['lungs',39,24,'L'],['spleen',38,31.8,'L'],['adrenal-glands',44.5,34.6,'L'],['kidneys',57.5,36.5,'R'],['large-intestine',63,43.5,'R']],
  bones: [['skull',50,8,'R'],['shoulder-blade',36.5,23.5,'L'],['spine',50,30,'R'],['pelvis',50,46,'R'],['femur',60.8,60,'R']],
  muscles: [['trapezius',44,18,'L'],['shoulder-muscles',68.5,23.2,'L'],['back-muscles',56,30,'R'],['glutes',42,50,'L'],['hamstrings',58.3,64.1,'R'],['calf',37.9,82.4,'L']],
  skin: [['skin',50,30,'R']]
 }
};
