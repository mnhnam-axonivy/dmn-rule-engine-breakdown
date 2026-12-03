import { attributes, DECISION_ID, DIAGRAM_NAME, inputId, requirementId, shapeId } from './dmn-format';

const NODE_WIDTH = 160;
const NODE_HEIGHT = 80;
const NODE_GAP = 40;
const MARGIN = 60;
const DECISION_Y = 80;
const INPUT_Y = 300;

const shape = (elementId: string, x: number, y: number) => ({
  ...attributes({ id: shapeId(elementId), dmnElementRef: elementId, isCollapsed: false, isListedInputData: false }),
  'dc:Bounds': attributes({ x, y, width: NODE_WIDTH, height: NODE_HEIGHT })
});

/** The decision above its inputs, each input joined to the decision. */
export const diagram = (inputCount: number) => {
  const inputs = Array.from({ length: inputCount }, (_, index) => index);
  const inputX = (index: number) => MARGIN + index * (NODE_WIDTH + NODE_GAP);
  const decisionX = Math.trunc((inputX(0) + inputX(inputCount - 1)) / 2);
  return {
    'dmndi:DMNDiagram': {
      ...attributes({ id: '_diagram', name: DIAGRAM_NAME, useAlternativeInputDataShape: false }),
      'dmndi:DMNShape': [shape(DECISION_ID, decisionX, DECISION_Y), ...inputs.map(index => shape(inputId(index), inputX(index), INPUT_Y))],
      'dmndi:DMNEdge': inputs.map(index => ({
        ...attributes({
          id: `${requirementId(index)}_edge`,
          dmnElementRef: requirementId(index),
          sourceElement: shapeId(inputId(index)),
          targetElement: shapeId(DECISION_ID)
        }),
        'di:waypoint': [
          attributes({ x: inputX(index) + NODE_WIDTH / 2, y: INPUT_Y }),
          attributes({ x: decisionX + NODE_WIDTH / 2, y: DECISION_Y + NODE_HEIGHT })
        ]
      }))
    }
  };
};
