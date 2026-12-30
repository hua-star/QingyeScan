"""Export only UVDoc's normalized sampling grid so Android can work on the full source image."""
import hashlib, sys, onnx
from pathlib import Path
from onnx import helper,TensorProto
f=Path(sys.argv[1])
assert hashlib.sha256(f.read_bytes()).hexdigest()=="54cab30dc2cf347b4f3d6971c833b1c3d84f5ef17280f1f6d15796bff20e63d6"
m=onnx.load(f)
nodes=list(m.graph.node)[10:245]
assert nodes[0].op_type=="Conv" and nodes[-1].output[0]=="p2o.pd_op.add.41.0"
nodes[0].input[0]="image"
nodes[-1].output[0]="grid"
used={name for node in nodes for name in node.input}
graph=helper.make_graph(nodes,"UVDoc_grid",
    [helper.make_tensor_value_info("image",TensorProto.FLOAT,[1,3,712,488])],
    [helper.make_tensor_value_info("grid",TensorProto.FLOAT,[1,2,45,31])],
    [x for x in m.graph.initializer if x.name in used])
m.graph.CopyFrom(graph)
onnx.checker.check_model(m)
onnx.save(m,Path(__file__).resolve().parents[1]/'assets'/'page-grid.onnx')
