INSERT INTO spool VALUES ('S1', 1500), ('S2', 1500);
INSERT INTO printer VALUES
('P1','FDM',220,220,250,400,'PLA','black','S1',true,now()),
('P2','FDM',220,220,250,400,'PLA','black','S2',true,now());
INSERT INTO print_profile VALUES
('B12','bracket-v1','FDM',200,180,20,400,'PLA',12,200,90,'bracket-12.gcode'),
('B02','bracket-v1','FDM',50,50,20,400,'PLA',2,36,18,'bracket-2.gcode');
